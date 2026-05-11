package com.wpb.spky.investigation.evidence;

import com.wpb.spky.investigation.InvestigationDtos.HeatmapRow;
import com.wpb.spky.investigation.InvestigationDtos.ServiceHeatmapView;
import com.wpb.spky.investigation.InvestigationDtos.TimelineEvent;
import com.wpb.spky.splunk.SplunkSearchResult;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class EvidenceBuildersTest {

    private final TimelineBuilder timelineBuilder = new TimelineBuilder();
    private final ServiceHeatmapBuilder heatmapBuilder = new ServiceHeatmapBuilder();

    @Test
    void timelineBuilderReturnsEmptyForNullOrEmptyResult() {
        assertThat(timelineBuilder.build(null)).isEmpty();
        assertThat(timelineBuilder.build(result(List.of()))).isEmpty();
    }

    @Test
    void timelineBuilderNormalizesLevelAndInfersEventType() {
        SplunkSearchResult result = result(List.of(
                row("2026-05-09T14:32:00.000Z", "checkout", "ERROR", "NullPointerException at handler", null),
                row("2026-05-09T14:32:01.000Z", "checkout", "WARN", "Read timeout when calling fees-api", null),
                row("2026-05-09T14:32:02.000Z", "fees", "info", "request received", null),
                row("2026-05-09T14:32:03.000Z", "fees", "warning", "retry attempt 1", null)
        ));

        List<TimelineEvent> events = timelineBuilder.build(result);

        assertThat(events).hasSize(4);
        assertThat(events.get(0).status()).isEqualTo("ERROR");
        assertThat(events.get(0).eventType()).isEqualTo("EXCEPTION");
        assertThat(events.get(1).eventType()).isEqualTo("TIMEOUT");
        // mixed-case level is upper-normalized
        assertThat(events.get(2).status()).isEqualTo("INFO");
        assertThat(events.get(2).eventType()).isEqualTo("INBOUND_REQUEST");
        assertThat(events.get(3).status()).isEqualTo("WARN");
        assertThat(events.get(3).eventType()).isEqualTo("RETRY");
    }

    @Test
    void timelineBuilderSortsByTimestampAscending() {
        SplunkSearchResult result = result(List.of(
                row("2026-05-09T14:32:05.000Z", "a", "INFO", "later", null),
                row("2026-05-09T14:32:01.000Z", "a", "INFO", "earlier", null),
                row("2026-05-09T14:32:03.000Z", "a", "INFO", "middle", null)
        ));

        List<TimelineEvent> events = timelineBuilder.build(result);

        assertThat(events).extracting(TimelineEvent::timestamp).containsExactly(
                "2026-05-09T14:32:01.000Z",
                "2026-05-09T14:32:03.000Z",
                "2026-05-09T14:32:05.000Z");
    }

    @Test
    void heatmapBuilderEmptyWhenNoEvents() {
        ServiceHeatmapView view = heatmapBuilder.build(List.of());
        assertThat(view.rows()).isEmpty();
        assertThat(view.buckets()).isEmpty();
        assertThat(view.windowFrom()).isNull();
    }

    @Test
    void heatmapBuilderRollsUpPerServiceAndSortsByErrorCount() {
        SplunkSearchResult splunk = result(List.of(
                row("2026-05-09T14:32:00.000Z", "checkout", "ERROR", "x", null),
                row("2026-05-09T14:32:01.000Z", "checkout", "ERROR", "x", null),
                row("2026-05-09T14:32:02.000Z", "checkout", "WARN", "x", null),
                row("2026-05-09T14:32:00.000Z", "fees", "ERROR", "x", null),
                row("2026-05-09T14:32:01.000Z", "fees", "INFO", "x", null),
                row("2026-05-09T14:32:02.000Z", "ledger", "INFO", "x", null)
        ));

        ServiceHeatmapView view = heatmapBuilder.build(timelineBuilder.build(splunk));

        assertThat(view.rows()).hasSize(3);
        // checkout has 2 errors -> first; fees has 1 error -> second; ledger has 0 -> last
        assertThat(view.rows().get(0).service()).isEqualTo("checkout");
        assertThat(view.rows().get(0).errorCount()).isEqualTo(2);
        assertThat(view.rows().get(0).warnCount()).isEqualTo(1);
        assertThat(view.rows().get(0).dominantLevel()).isEqualTo("ERROR");
        assertThat(view.rows().get(1).service()).isEqualTo("fees");
        assertThat(view.rows().get(2).service()).isEqualTo("ledger");
        assertThat(view.rows().get(2).dominantLevel()).isEqualTo("INFO");
        assertThat(view.buckets()).hasSize(8);
    }

    @Test
    void heatmapSparklineBucketsCarryDominantLevel() {
        SplunkSearchResult splunk = result(List.of(
                row("2026-05-09T14:32:00.000Z", "svc", "INFO", "x", null),
                row("2026-05-09T14:32:00.000Z", "svc", "ERROR", "x", null)
        ));
        ServiceHeatmapView view = heatmapBuilder.build(timelineBuilder.build(splunk));
        HeatmapRow row = view.rows().get(0);
        // both events fall into bucket 0; dominant level should be ERROR
        assertThat(row.sparkline().get(0).value()).isEqualTo(2);
        assertThat(row.sparkline().get(0).level()).isEqualTo("ERROR");
    }

    // ---- helpers ---------------------------------------------------------

    private static SplunkSearchResult result(List<Map<String, String>> rows) {
        return new SplunkSearchResult("sid-1", rows.size(), rows.size(), 0.1f, 100L,
                rows, "https://splunk.example/job/x");
    }

    private static Map<String, String> row(String time, String service, String level,
                                            String message, String duration) {
        Map<String, String> row = new LinkedHashMap<>();
        row.put("_time", time);
        row.put("service", service);
        row.put("level", level);
        row.put("message", message);
        if (duration != null) row.put("duration_ms", duration);
        return row;
    }
}
