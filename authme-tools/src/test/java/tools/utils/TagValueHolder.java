package tools.utils;

import tools.utils.TagValue.TextTagValue;

import java.util.LinkedHashMap;
import java.util.Map;


public final class TagValueHolder {

    private final Map<String, TagValue<?>> values;

    private TagValueHolder() {
        // Insertion order: rendered output must be identical between runs.
        this.values = new LinkedHashMap<>();
    }

    public static TagValueHolder create() {
        return new TagValueHolder();
    }

    public TagValueHolder put(String key, TagValue<?> value) {
        values.put(key, value);
        return this;
    }

    public TagValueHolder put(String key, String value) {
        values.put(key, new TextTagValue(value));
        return this;
    }

    public Map<String, TagValue<?>> getValues() {
        return values;
    }
}
