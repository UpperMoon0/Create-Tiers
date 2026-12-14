package com.createtiers.api;

import java.util.Locale;

/** Independently generated native component groups, including their required conversion variants. */
public enum TierComponentFamily {
    SHAFTS, COGWHEELS, GEARBOXES, CONTROLS;

    public String id() { return name().toLowerCase(Locale.ROOT); }

    public static TierComponentFamily parse(String id) {
        for (var family : values()) if (family.id().equals(id)) return family;
        throw new IllegalArgumentException("Unknown component family '" + id
                + "'; use shafts, cogwheels, gearboxes or controls");
    }
}
