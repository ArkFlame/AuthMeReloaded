package fr.xephi.authme.settings;

import ch.jalu.configme.properties.BaseProperty;
import ch.jalu.configme.properties.convertresult.ConvertErrorRecorder;
import ch.jalu.configme.resource.PropertyReader;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import static com.google.common.collect.Sets.newHashSet;

/**
 * Property whose value is a set of entries of a given enum.
 *
 * @param <E> the enum type
 */
public class EnumSetProperty<E extends Enum<E>> extends BaseProperty<Set<E>> {

    private final Class<E> enumClass;
    private final Map<String, E> constantsByName;

    @SafeVarargs
    public EnumSetProperty(Class<E> enumClass, String path, E... values) {
        super(path, newHashSet(values));
        this.enumClass = enumClass;
        E[] constants = enumClass.getEnumConstants();
        Map<String, E> lookup = new HashMap<>(constants.length);
        for (E constant : constants) {
            lookup.put(constant.name().toLowerCase(Locale.ROOT), constant);
        }
        this.constantsByName = Collections.unmodifiableMap(lookup);
    }

    @Override
    protected Set<E> getFromReader(PropertyReader reader, ConvertErrorRecorder errorRecorder) {
        Object entry = reader.getObject(getPath());
        if (entry instanceof Collection<?>) {
            Set<E> result = new LinkedHashSet<>();
            for (Object val : (Collection<?>) entry) {
                E constant = toEnum(String.valueOf(val));
                if (constant != null) {
                    result.add(constant);
                }
            }
            return result;
        }
        return null;
    }

    private E toEnum(String str) {
        return constantsByName.get(str.toLowerCase(Locale.ROOT));
    }

    /**
     * Returns the enum type of this property's entries.
     *
     * @return the enum class
     */
    public Class<E> getEnumClass() {
        return enumClass;
    }

    @Override
    public Object toExportValue(Set<E> value) {
        List<String> names = new ArrayList<>(value.size());
        for (E entry : value) {
            names.add(entry.name());
        }
        return names;
    }
}
