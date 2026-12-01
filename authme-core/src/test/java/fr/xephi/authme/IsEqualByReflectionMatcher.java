package fr.xephi.authme;

import org.hamcrest.Description;
import org.hamcrest.Matcher;
import org.hamcrest.TypeSafeMatcher;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Matcher which checks with reflection that all fields have the same value.
 * This matcher considers all non-static fields until the Object parent.
 */
public final class IsEqualByReflectionMatcher<T> extends TypeSafeMatcher<T> {

    private final T expected;

    private IsEqualByReflectionMatcher(T expected) {
        this.expected = expected;
    }

    /**
     * Creates a matcher that checks if all fields are the same as on the {@code expected} object.
     *
     * @param expected the object to match
     * @param <T> the object's type
     * @return the matcher for the expected object
     */
    public static <T> Matcher<T> hasEqualValuesOnAllFields(T expected) {
        return new IsEqualByReflectionMatcher<>(Objects.requireNonNull(expected, "expected"));
    }

    @Override
    protected boolean matchesSafely(T item) {
        return findMismatch(item) == null;
    }

    @Override
    public void describeTo(Description description) {
        description.appendText("parameters " + expected);
    }

    @Override
    protected void describeMismatchSafely(T item, Description description) {
        description.appendText(findMismatch(item));
    }

    /**
     * Returns a human-readable reason why the item does not match, or null if it does. Unlike a JUnit
     * assertion inside the matcher, this keeps the matcher usable inside Mockito argument matchers.
     *
     * @param item the object to check
     * @return the mismatch description, or null if all fields are equal
     */
    private String findMismatch(T item) {
        if (item == null || expected.getClass() != item.getClass()) {
            return "different class: expected " + expected.getClass().getName()
                + ", got " + (item == null ? "null" : item.getClass().getName());
        }
        for (Field field : getAllFields(expected)) {
            Object lhsValue = ReflectionTestUtils.getFieldValue(field, expected);
            Object rhsValue = ReflectionTestUtils.getFieldValue(field, item);
            if (!Objects.equals(lhsValue, rhsValue)) {
                return "field '" + field.getName() + "' was '" + rhsValue
                    + "' instead of '" + lhsValue + "'";
            }
        }
        return null;
    }

    private static List<Field> getAllFields(Object object) {
        List<Field> fields = new ArrayList<>();
        Class<?> currentClass = object.getClass();
        while (currentClass != null && currentClass != Object.class) {
            for (Field field : currentClass.getDeclaredFields()) {
                if (!Modifier.isStatic(field.getModifiers()) && !field.isSynthetic()) {
                    fields.add(field);
                }
            }
            currentClass = currentClass.getSuperclass();
        }
        return fields;
    }
}
