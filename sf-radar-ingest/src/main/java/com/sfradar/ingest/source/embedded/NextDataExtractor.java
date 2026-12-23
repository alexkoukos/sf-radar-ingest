package com.sfradar.ingest.source.embedded;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Locates and parses the {@code <script id="__NEXT_DATA__">}
 * tag that Luma's Next.js pages embed on every page render (discover pages,
 * community calendar pages, event pages all use it). This is a standard,
 * single self-contained JSON document - not React Server Component streaming
 * chunks - so extraction is a plain substring-and-parse, no reassembly logic.
 *
 * <p>Confirmed against real luma.com/sf and luma.com/calendar/* responses
 * during planning; see src/test/resources/luma-discover-sf-sample.html.
 */
public final class NextDataExtractor {

    /** Matches on the id alone: Next.js adds other attributes (crossorigin, nonce) depending on Luma's config. */
    private static final Pattern SCRIPT_OPEN_TAG = Pattern.compile("<script(?=\\s)[^>]*\\sid=\"__NEXT_DATA__\"[^>]*>");
    private static final String SCRIPT_CLOSE_MARKER = "</script>";

    private final ObjectMapper objectMapper;

    public NextDataExtractor(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public JsonNode extract(String html) {
        Matcher openTag = SCRIPT_OPEN_TAG.matcher(html);
        if (!openTag.find()) {
            if (html.contains("self.__next_f.push")) {
                throw new NextDataShapeException(
                    "__NEXT_DATA__ script tag not found, but self.__next_f.push chunks are present - "
                        + "Luma has moved this page from the Next.js Pages Router to App Router / RSC "
                        + "streaming. The extractor needs an RSC-chunk reassembly path before this "
                        + "target can be scraped again.");
            }
            throw new NextDataShapeException(
                "__NEXT_DATA__ script tag not found - Luma's page structure has likely changed "
                    + "(the tag itself is gone, not just a field inside it)");
        }
        int contentStart = openTag.end();
        int contentEnd = html.indexOf(SCRIPT_CLOSE_MARKER, contentStart);
        if (contentEnd == -1) {
            throw new NextDataShapeException(
                "__NEXT_DATA__ script tag has no closing </script> tag within the fetched document");
        }
        String jsonText = html.substring(contentStart, contentEnd);
        try {
            return objectMapper.readTree(jsonText);
        } catch (Exception e) {
            throw new NextDataShapeException(
                "__NEXT_DATA__ content is not valid JSON - Luma's payload format has likely changed", e);
        }
    }
}
