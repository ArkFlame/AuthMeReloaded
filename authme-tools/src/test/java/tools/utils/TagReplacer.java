package tools.utils;

import tools.utils.TagValue.NestedTagValue;
import tools.utils.TagValue.TextTagValue;

import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Class responsible for replacing template tags to actual content.
 * For all files, the following tags are defined:
 * <ul>
 *   <li>{gen_date}    – the generation date</li>
 *   <li>{gen_warning} - warning not to edit the generated file directly</li>
 *   <li>{gen_footer}  - info footer with a link to the dev repo so users can find the most up-to-date
 *                       version (in case the page is viewed on a fork)</li>
 * </ul>
 */
public final class TagReplacer {
    /**
     * Fixed generation timestamp: generated docs must be byte-identical between runs, so the current
     * time is not used. The value matches the repository's pinned {@code project.build.outputTimestamp}.
     */
    static final Instant GENERATION_INSTANT = Instant.parse("2024-01-01T00:00:00Z");
    private static final String GENERATION_DATE = DateTimeFormatter.ISO_INSTANT.format(GENERATION_INSTANT);

    private static final Map<String, Pattern> OPTIONAL_PATTERNS = new ConcurrentHashMap<>();
    private static final Map<String, Pattern> ITERATE_PATTERNS = new ConcurrentHashMap<>();

    private TagReplacer() {
    }

    /**
     * Replace a template with default tags and custom ones supplied by a map.
     *
     * @param template The template to process
     * @param tagValues Container with tags and their associated values
     * @return The filled template
     */
    public static String applyReplacements(String template, TagValueHolder tagValues) {
        String result = template;
        for (Map.Entry<String, TagValue<?>> tagRule : tagValues.getValues().entrySet()) {
            final String name = tagRule.getKey();

            if (tagRule.getValue() instanceof TextTagValue) {
                final TextTagValue value = (TextTagValue) tagRule.getValue();
                result = replaceOptionalTag(result, name, value)
                    .replace("{" + name + "}", value.getValue());
            } else if (tagRule.getValue() instanceof NestedTagValue) {
                final NestedTagValue value = (NestedTagValue) tagRule.getValue();
                result = replaceIterateTag(replaceOptionalTag(result, name, value), name, value);
            } else {
                throw new IllegalStateException("Unknown tag value type");
            }
        }
        String curDate = GENERATION_DATE;
        return result
            .replace("{gen_date}", curDate)
            .replace("{gen_warning}", "AUTO-GENERATED FILE! Do not edit this directly")
            .replace("{gen_footer}", "---\n\nThis page was automatically generated on the"
                + " [AuthMe/AuthMeReloaded repository](" + ToolsConstants.DOCS_FOLDER_URL + ")"
                + " on " + curDate);
    }

    private static String replaceOptionalTag(String text, String tagName, TagValue<?> tagValue) {
        Pattern regex = OPTIONAL_PATTERNS.computeIfAbsent(tagName, name -> Pattern.compile(
            "\\[" + Pattern.quote(name) + "](.*?)\\[/" + Pattern.quote(name) + "]", Pattern.DOTALL));
        Matcher matcher = regex.matcher(text);

        if (!matcher.find()) {
            // Couldn't find results, so just return text as it is
            return text;
        }
        if (tagValue.isEmpty()) {
            // Tag is empty, replace [tagName]some_text[/tagName] to nothing
            return matcher.replaceAll("");
        }
        // Each tag must keep its own body: a single replaceAll would copy the first body to every tag
        StringBuffer result = new StringBuffer();
        do {
            matcher.appendReplacement(result, Matcher.quoteReplacement(matcher.group(1)));
        } while (matcher.find());
        matcher.appendTail(result);
        return result.toString();
    }

    /**
     * Replace iterating tags with the value. Tags of the type [#tag]...[/#tag] specify to iterate over the
     * entries in {@link NestedTagValue} and to apply any replacements in there.
     *
     * @param text The file text
     * @param tagName The tag name to handle
     * @param tagValue The associated value
     * @return The text with the applied replacement
     */
    private static String replaceIterateTag(String text, String tagName, NestedTagValue tagValue) {
        Pattern regex = ITERATE_PATTERNS.computeIfAbsent(tagName, name -> Pattern.compile(
            "\\[#" + Pattern.quote(name) + "](.*?)\\[/#" + Pattern.quote(name) + "]\\s?", Pattern.DOTALL));
        Matcher matcher = regex.matcher(text);

        if (!matcher.find()) {
            return text;
        } else if (tagValue.isEmpty()) {
            return matcher.replaceAll("");
        }
        StringBuffer result = new StringBuffer();
        do {
            String innerTemplate = matcher.group(1).trim() + "\n";
            StringBuilder rendered = new StringBuilder();
            for (TagValueHolder entry : tagValue.getValue()) {
                rendered.append(applyReplacements(innerTemplate, entry));
            }
            matcher.appendReplacement(result, Matcher.quoteReplacement(rendered.toString()));
        } while (matcher.find());
        matcher.appendTail(result);
        return result.toString();
    }

}
