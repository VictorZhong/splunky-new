package com.wpb.spky.investigation.evidence;

import com.wpb.spky.investigation.InvestigationDtos.HeatmapBucketLabel;
import com.wpb.spky.investigation.InvestigationDtos.HeatmapCell;
import com.wpb.spky.investigation.InvestigationDtos.HeatmapRow;
import com.wpb.spky.investigation.InvestigationDtos.ServiceHeatmapView;
import com.wpb.spky.investigation.InvestigationDtos.TimelineEvent;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Build a per-service rollup with sparkline buckets from the already-derived
 * timeline. We deliberately consume the timeline (not the raw rows) so the
 * heatmap and timeline are guaranteed to agree on event count and severity
 * categorization. This also keeps the raw Splunk payload from leaking outside
 * {@link com.wpb.spky.investigation.InvestigationService} — the heatmap is a
 * pure derived view.
 *
 * <p>Sorted descending by error count then total. Top {@value #MAX_ROWS}
 * services only — handoff §7.3 caps the heatmap.
 */
@Component
public class ServiceHeatmapBuilder {

    private static final int SPARKLINE_BUCKETS = 8;
    private static final int MAX_ROWS = 10;

    public ServiceHeatmapView build(List<TimelineEvent> timeline) {
        if (timeline == null || timeline.isEmpty()) {
            return new ServiceHeatmapView(List.of(), List.of(), null, null);
        }

        long min = Long.MAX_VALUE;
        long max = Long.MIN_VALUE;
        for (TimelineEvent e : timeline) {
            long t = parse(e.timestamp());
            if (t < min) min = t;
            if (t > max) max = t;
        }
        if (min == Long.MAX_VALUE) {
            return new ServiceHeatmapView(List.of(), List.of(), null, null);
        }
        long span = Math.max(1, max - min);

        Map<String, Acc> byService = new LinkedHashMap<>();
        for (TimelineEvent e : timeline) {
            Acc acc = byService.computeIfAbsent(e.service(), k -> new Acc(k));
            String level = normalizeLevel(e.status());
            acc.bump(level);
            int bucket = Math.min(
                    SPARKLINE_BUCKETS - 1,
                    (int) (((parse(e.timestamp()) - min) * SPARKLINE_BUCKETS) / span));
            acc.touchBucket(bucket, level);
        }

        List<HeatmapRow> rows = new ArrayList<>();
        for (Acc acc : byService.values()) {
            rows.add(new HeatmapRow(
                    acc.service,
                    acc.errorCount,
                    acc.warnCount,
                    acc.infoCount,
                    acc.errorCount + acc.warnCount + acc.infoCount,
                    dominantLevel(acc),
                    toSparkline(acc.buckets, acc.bucketLevels)
            ));
        }
        rows.sort((a, b) -> {
            int byErr = Integer.compare(b.errorCount(), a.errorCount());
            return byErr != 0 ? byErr : Integer.compare(b.totalCount(), a.totalCount());
        });
        if (rows.size() > MAX_ROWS) {
            rows = new ArrayList<>(rows.subList(0, MAX_ROWS));
        }

        List<HeatmapBucketLabel> buckets = bucketLabels(min, max);
        return new ServiceHeatmapView(
                List.copyOf(rows),
                buckets,
                Instant.ofEpochMilli(min).toString(),
                Instant.ofEpochMilli(max).toString());
    }

    private static List<HeatmapBucketLabel> bucketLabels(long min, long max) {
        List<HeatmapBucketLabel> labels = new ArrayList<>(SPARKLINE_BUCKETS);
        long span = Math.max(1, max - min);
        long step = Math.max(1, span / SPARKLINE_BUCKETS);
        for (int i = 0; i < SPARKLINE_BUCKETS; i++) {
            long start = min + i * step;
            long end = i == SPARKLINE_BUCKETS - 1 ? max : start + step;
            labels.add(new HeatmapBucketLabel(
                    i,
                    Instant.ofEpochMilli(start).toString(),
                    Instant.ofEpochMilli(end).toString()));
        }
        return List.copyOf(labels);
    }

    private static List<HeatmapCell> toSparkline(int[] counts, String[] levels) {
        List<HeatmapCell> cells = new ArrayList<>(counts.length);
        for (int i = 0; i < counts.length; i++) {
            cells.add(new HeatmapCell(counts[i], levels[i] == null ? "INFO" : levels[i]));
        }
        return List.copyOf(cells);
    }

    private static String dominantLevel(Acc acc) {
        if (acc.errorCount > 0) return "ERROR";
        if (acc.warnCount > 0) return "WARN";
        return "INFO";
    }

    private static String normalizeLevel(String raw) {
        if (raw == null) return "INFO";
        String upper = raw.toUpperCase();
        if (upper.equals("ERROR") || upper.equals("FATAL") || upper.equals("CRITICAL")) return "ERROR";
        if (upper.equals("WARN") || upper.equals("WARNING")) return "WARN";
        return "INFO";
    }

    private static long parse(String ts) {
        try {
            return Instant.parse(ts).toEpochMilli();
        } catch (Exception ex) {
            return 0L;
        }
    }

    private static final class Acc {
        final String service;
        int errorCount;
        int warnCount;
        int infoCount;
        final int[] buckets = new int[SPARKLINE_BUCKETS];
        final String[] bucketLevels = new String[SPARKLINE_BUCKETS];

        Acc(String service) {
            this.service = service;
        }

        void bump(String level) {
            switch (level) {
                case "ERROR" -> errorCount++;
                case "WARN" -> warnCount++;
                default -> infoCount++;
            }
        }

        void touchBucket(int idx, String level) {
            buckets[idx]++;
            bucketLevels[idx] = mostSevere(bucketLevels[idx], level);
        }

        private static String mostSevere(String a, String b) {
            int rankA = rank(a);
            int rankB = rank(b);
            return rankA >= rankB ? (a == null ? b : a) : b;
        }

        private static int rank(String level) {
            if (level == null) return -1;
            return switch (level) {
                case "ERROR" -> 2;
                case "WARN" -> 1;
                default -> 0;
            };
        }
    }
}
