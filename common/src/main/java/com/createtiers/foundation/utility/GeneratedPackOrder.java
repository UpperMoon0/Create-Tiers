package com.createtiers.foundation.utility;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/** Keeps generated defaults below authored packs, including saved selections from older versions. */
public final class GeneratedPackOrder {
    private GeneratedPackOrder() {}

    public static <T> List<T> normalize(List<T> packs, Function<T, String> id) {
        List<T> result = new ArrayList<>(packs.size());
        for (T pack : packs) if (isGenerated(id.apply(pack))) result.add(pack);
        for (T pack : packs) if (!isGenerated(id.apply(pack))) result.add(pack);
        return List.copyOf(result);
    }

    private static boolean isGenerated(String id) {
        return "createtiers:dynamic".equals(id) || "createtiers:dynamic_server".equals(id);
    }
}
