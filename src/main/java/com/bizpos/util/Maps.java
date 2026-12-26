package com.bizpos.util;

import java.util.LinkedHashMap;
import java.util.Map;

/** Small helper to build ordered maps with null-friendly values: Maps.of("key", value, ...). */
public final class Maps {

    private Maps() {
    }

    public static Map<String, Object> of(Object... keyValues) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i + 1 < keyValues.length; i += 2) {
            map.put(String.valueOf(keyValues[i]), keyValues[i + 1]);
        }
        return map;
    }
}
