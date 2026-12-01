package fr.xephi.authme.util.lazytags;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static fr.xephi.authme.util.lazytags.TagBuilder.createTag;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.equalTo;

/**
 * Test for {@link TagReplacer}.
 */
class TagReplacerTest {

    @Test
    void shouldReplaceTags() {
        TestTagService tagService = new TestTagService();
        List<Tag<Integer>> tags = tagService.getAvailableTags();
        List<String> messages = Arrays.asList("pi = %PI", "for i = %self, i^2 = %square", "%self %self %PI");

        TagReplacer<Integer> tagReplacer = TagReplacer.newReplacer(tags, messages);
        List<String> result = tagReplacer.getAdaptedMessages(3);

        assertThat(tagService.piCount, equalTo(1));
        assertThat(tagService.selfCount, equalTo(1));
        assertThat(tagService.doubleCount, equalTo(0));
        assertThat(tagService.squareCount, equalTo(1));
        assertThat(result, contains("pi = 3.14159", "for i = 3, i^2 = 9", "3 3 3.14159"));
    }

    @Test
    void shouldNotCallUnusedTags() {
        TestTagService tagService = new TestTagService();
        List<Tag<Integer>> tags = tagService.getAvailableTags();
        List<String> messages = Arrays.asList("pi = %PI", "double i = %double");

        TagReplacer<Integer> tagReplacer = TagReplacer.newReplacer(tags, messages);
        List<String> result1 = tagReplacer.getAdaptedMessages(-4);
        List<String> result2 = tagReplacer.getAdaptedMessages(0);

        assertThat(tagService.piCount, equalTo(2));
        assertThat(tagService.selfCount, equalTo(0));
        assertThat(tagService.doubleCount, equalTo(2));
        assertThat(tagService.squareCount, equalTo(0));
        assertThat(result1, contains("pi = 3.14159", "double i = -8"));
        assertThat(result2, contains("pi = 3.14159", "double i = 0"));
    }

    @Test
    void shouldNotReplaceTagsInsideInsertedValues() {
        List<Tag<String>> tags = Arrays.asList(
            createTag("%first", () -> "%second"),
            createTag("%second", () -> "wrong"));

        TagReplacer<String> tagReplacer = TagReplacer.newReplacer(tags, Arrays.asList("%first"));

        assertThat(tagReplacer.getAdaptedMessages(null), contains("%second"));
    }

    @Test
    void shouldInsertReplacementCharactersLiterally() {
        List<Tag<String>> tags = Arrays.asList(createTag("%value", () -> "$1\\two"));

        TagReplacer<String> tagReplacer = TagReplacer.newReplacer(tags, Arrays.asList("[%value]"));

        assertThat(tagReplacer.getAdaptedMessages(null), contains("[$1\\two]"));
    }

    static final class TestTagService {
        int piCount, selfCount, doubleCount, squareCount;

        String pi() {
            ++piCount;
            return "3.14159";
        }

        String self(int i) {
            ++selfCount;
            return Integer.toString(i);
        }

        String calcDouble(int i) {
            ++doubleCount;
            return Integer.toString(2 * i);
        }

        String calcSquare(int i) {
            ++squareCount;
            return Integer.toString(i * i);
        }

        List<Tag<Integer>> getAvailableTags() {
            return Arrays.asList(
                createTag("%PI", this::pi),
                createTag("%self", this::self),
                createTag("%double", this::calcDouble),
                createTag("%square", this::calcSquare));
        }
    }

}
