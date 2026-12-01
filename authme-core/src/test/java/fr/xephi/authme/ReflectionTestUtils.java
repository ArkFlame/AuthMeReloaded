package fr.xephi.authme;

import ch.jalu.injector.handlers.postconstruct.PostConstructMethodInvoker;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

import static java.lang.String.format;

/**
 * Offers reflection functionality to set up tests. Use only when absolutely necessary.
 */
public final class ReflectionTestUtils {

    private ReflectionTestUtils() {
        // Util class
    }

    /**
     * Sets the field of a given object to a new value with reflection. Fields declared on a superclass
     * are supported as well.
     *
     * @param clazz the class declaring the field
     * @param instance the instance to modify (pass null for static fields)
     * @param fieldName the field name
     * @param value the value to set the field to
     * @param <T> the instance type
     */
    public static <T> void setField(Class<? super T> clazz, T instance, String fieldName, Object value) {
        Field field = getField(clazz, fieldName);
        try {
            field.set(instance, value);
        } catch (IllegalAccessException | IllegalArgumentException e) {
            throw new IllegalStateException(
                format("Could not set value to field '%s' for instance '%s' of class '%s'",
                    fieldName, instance, clazz.getName()), e);
        }
    }

    /**
     * Sets the field on the given instance to the new value.
     *
     * @param instance the instance to modify
     * @param fieldName the field name
     * @param value the value to set the field to
     */
    @SuppressWarnings("unchecked")
    public static void setField(Object instance, String fieldName, Object value) {
        setField((Class) instance.getClass(), instance, fieldName, value);
    }

    /**
     * Finds a declared field on the given class or one of its superclasses and makes it accessible.
     *
     * @param clazz the class to inspect
     * @param fieldName the field name
     * @return the accessible field
     */
    private static Field getField(Class<?> clazz, String fieldName) {
        NoSuchFieldException notFound = null;
        for (Class<?> current = clazz; current != null; current = current.getSuperclass()) {
            try {
                Field field = current.getDeclaredField(fieldName);
                field.setAccessible(true);
                return field;
            } catch (NoSuchFieldException e) {
                notFound = e;
            }
        }
        throw new IllegalStateException(format("Could not get field '%s' from class '%s'",
            fieldName, clazz.getName()), notFound);
    }

    /**
     * Returns the value of the named field. Fields declared on a superclass are supported as well.
     *
     * @param clazz the class declaring the field
     * @param instance the instance to get the value from (null for static fields)
     * @param fieldName the field name
     * @param <T> the instance type
     * @param <V> type of the field
     * @return value of the field
     */
    @SuppressWarnings("unchecked")
    public static <T, V> V getFieldValue(Class<T> clazz, T instance, String fieldName) {
        return (V) getFieldValue(getField(clazz, fieldName), instance);
    }

    /**
     * Returns the value of the field on the given instance. Wraps exceptions into a runtime exception.
     *
     * @param field the field to read
     * @param instance the instance to get the value from, null if field is static
     * @param <V> type of the field
     * @return value of the field
     */
    @SuppressWarnings("unchecked")
    public static <V> V getFieldValue(Field field, Object instance) {
        field.setAccessible(true);
        try {
            return (V) field.get(instance);
        } catch (IllegalAccessException | IllegalArgumentException e) {
            throw new IllegalStateException("Could not get value of field '" + field.getName() + "'", e);
        }
    }

    /**
     * Returns the method on the given class (or a superclass) with the supplied parameter types.
     *
     * @param clazz the class to retrieve a method from
     * @param methodName the name of the method
     * @param parameterTypes the parameter types the method to retrieve has
     * @return the method of the class, set to be accessible
     */
    public static Method getMethod(Class<?> clazz, String methodName, Class<?>... parameterTypes) {
        NoSuchMethodException notFound = null;
        for (Class<?> current = clazz; current != null; current = current.getSuperclass()) {
            try {
                Method method = current.getDeclaredMethod(methodName, parameterTypes);
                method.setAccessible(true);
                return method;
            } catch (NoSuchMethodException e) {
                notFound = e;
            }
        }
        throw new IllegalStateException("Could not retrieve method '" + methodName + "' from class '"
            + clazz.getName() + "'", notFound);
    }

    /**
     * Invokes the given method on the provided instance with the given parameters. Exceptions thrown
     * by the invoked method are unwrapped so that callers see the original cause.
     *
     * @param method the method to invoke
     * @param instance the instance to invoke the method on (null for static methods)
     * @param parameters the parameters to pass to the method
     * @param <V> return value of the method
     * @return method return value
     */
    @SuppressWarnings("unchecked")
    public static <V> V invokeMethod(Method method, Object instance, Object... parameters) {
        method.setAccessible(true);
        try {
            return (V) method.invoke(instance, parameters);
        } catch (InvocationTargetException e) {
            Throwable cause = e.getCause();
            throw new IllegalStateException("Could not invoke method '" + method + "'",
                cause == null ? e : cause);
        } catch (IllegalAccessException | IllegalArgumentException e) {
            throw new IllegalStateException("Could not invoke method '" + method + "'", e);
        }
    }

    /**
     * Runs all methods annotated with {@link javax.annotation.PostConstruct} on the given instance
     * (including such methods on superclasses).
     *
     * @param instance the instance to process
     */
    public static void invokePostConstructMethods(Object instance) {
        // Use the implementation of the injector to invoke all @PostConstruct methods the same way
        new PostConstructMethodInvoker().postProcess(instance, null, null);
    }
}
