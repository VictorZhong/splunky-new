package com.wpb.spky.investigation.evidence;

import com.wpb.spky.investigation.InvestigationDtos.TimelineEvent;
import com.wpb.spky.splunk.SplunkSearchResult;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Build timeline events from raw Splunk rows. One event per row, sorted by
 * timestamp ascending, with normalized severity {@code level} and a
 * synthesized {@code eventType}. The raw rows themselves are <strong>not</strong>
 * persisted — only the derived events are surfaced to the frontend (and may
 * later be persisted as part of {@code result_payload_json}).
 *
 * <p>The frontend renders one tick per event in {@code <TimelineChart>}; lane
 * grouping by service happens client-side because that's a presentation
 * concern, not a data concern.
 */
@Component
public class TimelineBuilder {

    /** Cap timeline events to keep payloads under control even when the
     *  underlying Splunk row cap is raised. */
    private static final int MAX_EVENTS = 500;

    public List<TimelineEvent> build(SplunkSearchResult result) {
        if (result == null || result.rows() == null || result.rows().isEmpty()) {
            return List.of();
        }
        List<Map<String, String>> rows = result.rows();
        List<TimelineEvent> events = new ArrayList<>(Math.min(rows.size(), MAX_EVENTS));
        int limit = Math.min(rows.size(), MAX_EVENTS);

        for (int i = 0; i < limit; i++) {
            Map<String, String> row = rows.get(i);
            String timestamp = pickTimestamp(row);
            String service = pickService(row);
            String level = normalizeLevel(pickAny(row, "level", "severity", "log_level"));
            String message = truncate(pickAny(row, "message", "_raw"), 280);
            String eventType = inferEventType(row, level, message);

            events.add(new TimelineEvent(
                    "evt-%04d".formatted(i + 1),
                    timestamp,
                    service,
                    eventType,
                    level,
                    parseDuration(row),
                    message,
                    List.of("log-%03d".formatted(i + 1)),
                    null
            ));
        }
        events.sort((a, b) -> compareTimestamps(a.timestamp(), b.timestamp()));
        return events;
    }

    static String normalizeLevel(String raw) {
        if (raw == null || raw.isBlank()) return "INFO";
        String upper = raw.trim().toUpperCase(Locale.ROOT);
        if (upper.startsWith("ERR") || upper.equals("FATAL") || upper.equals("CRITICAL")) return "ERROR";
        if (upper.startsWith("WARN")) return "WARN";
        return "INFO";
    }

    static String inferEventType(Map<String, String> row, String level, String message) {
        String explicit = pickAny(row, "eventType", "event_type", "sourcetype");
        if (explicit != null && !explicit.isBlank()) return explicit;
        String haystack = (message == null ? "" : message).toLowerCase(Locale.ROOT);
        if (haystack.contains("timeout") || haystack.contains("timed out")) return "TIMEOUT";
        if (haystack.contains("exception") || "ERROR".equals(level)) return "EXCEPTION";
        if (haystack.contains("4xx") || haystack.contains("5xx") || haystack.contains("status=5"))
            return "ERROR_RESPONSE";
        if (haystack.contains("retry")) return "RETRY";
        if (haystack.contains("inbound") || haystack.contains("request received")) return "INBOUND_REQUEST";
        if (haystack.contains("downstream") || haystack.contains("calling")) return "DOWNSTREAM_CALL";
        return "INFO".equals(level) ? "INFO_EVENT" : level + "_EVENT";
    }

    private static String pickTimestamp(Map<String, String> row) {
        String raw = pickAny(row, "_time", "time", "timestamp");
        if (raw == null || raw.isBlank()) {
            return Instant.EPOCH.toString();
        }
        return raw;
    }

    private static String pickService(Map<String, String> row) {
        String s = pickAny(row, "service", "app", "appd", "host");
        return (s == null || s.isBlank()) ? "unknown" : s;
    }

    private static Integer parseDuration(Map<String, String> row) {
        String raw = pickAny(row, "duration_ms", "durationMs", "elapsed_ms", "duration");
        if (raw == null || raw.isBlank()) return null;
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static String pickAny(Map<String, String> row, String... keys) {
        if (row == null) return null;
        for (String key : keys) {
            String value = row.get(key);
            if (value != null && !value.isBlank()) return value;
        }
        return null;
    }

    private static String truncate(String value, int max) {
        if (value == null) return null;
        if (value.length() <= max) return value;
        return value.substring(0, max) + "...";
    }

    private static int compareTimestamps(String a, String b) {
        try {
            return Instant.parse(a).compareTo(Instant.parse(b));
        } catch (Exception ex) {
            return safe(a).compareTo(safe(b));
        }
    }

    private static String safe(String s) {
        return s == null ? "" : s;
    }

    /** Bucketize the timeline into {@code count} time buckets between min and
     *  max event timestamps. Used by {@link ServiceHeatmapBuilder} so both
     *  views agree on the time axis. */
    static List<TimeBucket> buckets(List<TimelineEvent> events, int count) {
        if (events.isEmpty() || count <= 0) return List.of();
        long min = parse(events.get(0).timestamp());
        long max = min;
        for (TimelineEvent e : events) {
            long t = parse(e.timestamp());
            if (t < min) min = t;
            if (t > max) max = t;
        }
        long span = Math.max(1, max - min);
        List<TimeBucket> result = new ArrayList<>(count);
        Map<Integer, TimeBucket> known = new LinkedHashMap<>();
        long step = Math.max(1, span / count);
        for (int i = 0; i < count; i++) {
            long start = min + i * step;
            long end = (i == count - 1) ? max : start + step;
            TimeBucket bucket = new TimeBucket(i, start, end);
            known.put(i, bucket);
            result.add(bucket);
        }
        return result;
    }

    private static long parse(String ts) {
        try {
            return Instant.parse(ts).toEpochMilli();
        } catch (Exception ex) {
            return 0L;
        }
    }

    record TimeBucket(int index, long startMs, long endMs) {
        int indexFor(long timestamp) {
            if (timestamp <= startMs) return index;
            if (timestamp >= endMs) return index;
            return index;
        }
    }
}
