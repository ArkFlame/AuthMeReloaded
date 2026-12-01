package fr.xephi.authme.settings.properties;

import ch.jalu.configme.resource.PropertyReader;
import fr.xephi.authme.TestHelper;
import fr.xephi.authme.settings.EnumSetProperty;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Set;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

/**
 * Test for {@link EnumSetProperty}.
 */
class EnumSetPropertyTest {

    @BeforeAll
    static void setUpLogger() {
        TestHelper.setupLogger();
    }

    @Test
    void shouldParseEnumValuesCaseInsensitivelyAndIgnoreUnknownOnes() {
        // given
        EnumSetProperty<TestEnum> property = new EnumSetProperty<>(TestEnum.class, "test.enums");
        PropertyReader reader = mock(PropertyReader.class);
        given(reader.getObject("test.enums")).willReturn(Arrays.asList("FIRST", "second", "unknown", 7));

        // when
        Set<TestEnum> values = property.determineValue(reader).getValue();

        // then
        assertThat(values, contains(TestEnum.FIRST, TestEnum.SECOND));
        List<?> exported = (List<?>) property.toExportValue(values);
        assertThat(exported, contains((Object) "FIRST", (Object) "SECOND"));
    }
}
