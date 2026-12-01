package tools.utils;

import org.junit.jupiter.api.Test;
import tools.utils.TagValue.NestedTagValue;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link TagReplacer} and {@link TagValueHolder} determinism.
 */
class TagReplacerTest {

    private static final String TEMPLATE = "{gen_warning}\nGenerated: {gen_date}\n{gen_footer}\n";

    @Test
    void rendersIdenticalOutputOnConsecutiveRuns() {
        String first = TagReplacer.applyReplacements(TEMPLATE, TagValueHolder.create());
        String second = TagReplacer.applyReplacements(TEMPLATE, TagValueHolder.create());

        assertEquals(first, second);
        assertTrue(first.contains(TagReplacer.GENERATION_INSTANT.toString()),
            "Expected a fixed ISO-8601 timestamp in: " + first);
    }

    @Test
    void tagValueHolderKeepsInsertionOrder() {
        TagValueHolder holder = TagValueHolder.create()
            .put("z", "1")
            .put("a", "2")
            .put("m", "3");

        List<String> keys = new ArrayList<>(holder.getValues().keySet());

        assertEquals(List.of("z", "a", "m"), keys);
    }

    @Test
    void nestedValuesRenderInInsertionOrder() {
        NestedTagValue rows = new NestedTagValue();
        rows.add(TagValueHolder.create().put("item", "first"));
        rows.add(TagValueHolder.create().put("item", "second"));
        String template = "[#items]{item}[/#items]";

        String result = TagReplacer.applyReplacements(template, TagValueHolder.create().put("items", rows));

        assertEquals("first\nsecond\n", result);
    }
}
