package com.createtiers.api;

import java.util.Objects;
import java.util.EnumSet;
import java.util.Set;

/**
 * Represents a tier for Create kinetic blocks.
 * Tiers are registered during startup via KubeJS or another mod integration.
 *
 * <p>Ordinary tier progression is derived from kinetic capability. Specialized tiers
 * opt out of that progression constraint; RPM and SU remain independent limits.</p>
 */
public class Tier implements Comparable<Tier> {

    private final String name;
    private final int maxRPM;
    private final int maxSU;
    private final int shaftColor;
    private final int cogwheelColor;
    private final String displayName;
    private final boolean specialized;
    private final Set<TierComponentFamily> components;
    private final TierVisuals visuals;
    private final Integer legacyLevel;

    /**
     * Creates a new Tier.
     *
     * @param name The internal/generated component name of the tier
     * @param maxRPM Maximum RPM this tiered component may receive
     * @param maxSU Hard stress-cap for a connected kinetic network containing this tier
     * @param shaftColor The color of the shaft (24-bit RGB)
     * @param cogwheelColor The color of the cogwheel (24-bit RGB)
     * @param displayName Optional display name for the tier
     */
    public Tier(String name, int maxRPM, int maxSU, int shaftColor, int cogwheelColor, String displayName) {
        this(name, maxRPM, maxSU, shaftColor, cogwheelColor, displayName, false);
    }

    public Tier(String name, int maxRPM, int maxSU, int shaftColor, int cogwheelColor,
            String displayName, boolean specialized) {
        this(name, maxRPM, maxSU, shaftColor, cogwheelColor, displayName, specialized,
                EnumSet.allOf(TierComponentFamily.class));
    }

    public Tier(String name, int maxRPM, int maxSU, int shaftColor, int cogwheelColor,
            String displayName, boolean specialized, Set<TierComponentFamily> components) {
        this(name, maxRPM, maxSU, shaftColor, cogwheelColor, displayName, specialized, components, TierVisuals.DEFAULT);
    }

    public Tier(String name, int maxRPM, int maxSU, int shaftColor, int cogwheelColor,
            String displayName, boolean specialized, Set<TierComponentFamily> components, TierVisuals visuals) {
        this(name, maxRPM, maxSU, shaftColor, cogwheelColor, displayName, specialized, components, visuals, null);
    }

    private Tier(String name, int maxRPM, int maxSU, int shaftColor, int cogwheelColor,
            String displayName, boolean specialized, Set<TierComponentFamily> components,
            TierVisuals visuals, Integer legacyLevel) {
        this.legacyLevel = legacyLevel;
        this.name = name;
        this.maxRPM = maxRPM;
        this.maxSU = maxSU;
        this.shaftColor = shaftColor;
        this.cogwheelColor = cogwheelColor;
        this.displayName = displayName != null ? displayName : name;
        this.specialized = specialized;
        this.components = Set.copyOf(components);
        this.visuals = Objects.requireNonNull(visuals, "visuals");
    }

    public Tier(String name, int maxRPM, int maxSU) {
        this(name, maxRPM, maxSU, 0xFFFFFF, 0xFFFFFF, null);
    }

    /** Legacy script lookup only. Never participates in identity, ordering or progression. */
    @Deprecated
    public Integer getTier() { return legacyLevel; }

    public String getName() { return name; }
    public int getMaxRPM() { return maxRPM; }
    public int getMaxSU() { return maxSU; }
    public int getShaftColor() { return shaftColor; }
    public int getCogwheelColor() { return cogwheelColor; }
    public String getDisplayName() { return displayName; }

    /** Opts out of the ordinary monotonic progression validation, not runtime limits. */
    public boolean isSpecialized() { return specialized; }

    public Set<TierComponentFamily> getComponents() { return components; }

    public TierVisuals getVisuals() { return visuals; }
    public int getRenderedShaftColor() { return visuals.shaftColor(shaftColor); }
    public int getRenderedCogwheelColor() { return visuals.cogwheelColor(cogwheelColor); }

    public boolean generates(TierComponentFamily family) { return components.contains(family); }

    /** True only when neither independent limit would be reduced. Not recipe authorization. */
    public boolean dominatesOrEquals(Tier other) {
        Objects.requireNonNull(other, "tier");
        return maxRPM >= other.maxRPM && maxSU >= other.maxSU;
    }

    /** Primary visual color retained for API compatibility. */
    public int getColor() { return cogwheelColor; }

    /**
     * Legacy derived processing-speed helper retained for compatibility.
     * This is not the kinetic RPM limit; use {@link #getMaxRPM()} for that.
     */
    public int getMaxSpeed() {
        return maxRPM / 2;
    }

    /**
     * Legacy derived capacity helper retained for compatibility.
     * This is not the connected-network stress limit; use {@link #getMaxSU()} for that.
     * Values outside the positive {@code int} range saturate at {@link Integer#MAX_VALUE}.
     */
    public int getMaxCapacity() {
        return (int) Math.min(2L * maxSU, Integer.MAX_VALUE);
    }

    public static Builder builder() {
        return new Builder();
    }

    /**
     * Deterministic presentation order, not an upgrade permission or dominance test.
     * Specialized tiers may cross in capability. Name breaks equal-limit ties.
     */
    @Override
    public int compareTo(Tier other) {
        int rpm = Integer.compare(this.maxRPM, other.maxRPM);
        if (rpm != 0) return rpm;
        int su = Integer.compare(this.maxSU, other.maxSU);
        if (su != 0) return su;
        return this.name.compareTo(other.name);
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj) return true;
        if (obj == null || getClass() != obj.getClass()) return false;
        Tier other = (Tier) obj;
        return maxRPM == other.maxRPM && maxSU == other.maxSU && name.equals(other.name);
    }

    @Override
    public int hashCode() {
        return Objects.hash(name, maxRPM, maxSU);
    }

    @Override
    public String toString() {
        return "Tier{" +
                "name='" + name + '\'' +
                ", maxRPM=" + maxRPM +
                ", maxSU=" + maxSU +
                ", shaftColor=" + String.format("#%06X", shaftColor) +
                ", cogwheelColor=" + String.format("#%06X", cogwheelColor) +
                '}';
    }

    /** Builder for startup integrations such as KubeJS and other mods. */
    public static class Builder {
        private String name = "tier";
        private int maxRPM = 256;
        private int maxSU = 1024;
        private int shaftColor = 0xFFFFFF;
        private int cogwheelColor = 0xFFFFFF;
        private String displayName = null;
        private boolean specialized = false;
        private Set<TierComponentFamily> components = EnumSet.allOf(TierComponentFamily.class);
        private Integer legacyLevel;

        public Builder legacyLevel(Integer value) {
            legacyLevel = value;
            return this;
        }

        private TierVisuals visuals = TierVisuals.DEFAULT;

        public Builder name(String name) {
            this.name = name;
            return this;
        }

        public Builder maxRPM(int maxRPM) {
            this.maxRPM = maxRPM;
            return this;
        }

        public Builder maxSU(int maxSU) {
            this.maxSU = maxSU;
            return this;
        }

        public Builder shaftColor(int color) {
            this.shaftColor = color;
            return this;
        }

        public Builder cogwheelColor(int color) {
            this.cogwheelColor = color;
            return this;
        }

        public Builder color(int color) {
            this.shaftColor = color;
            this.cogwheelColor = color;
            return this;
        }

        public Builder displayName(String displayName) {
            this.displayName = displayName;
            return this;
        }

        public Builder specialized(boolean specialized) {
            this.specialized = specialized;
            return this;
        }

        public Builder components(Set<TierComponentFamily> components) {
            this.components = Set.copyOf(components);
            return this;
        }

        public Builder visuals(TierVisuals visuals) {
            this.visuals = Objects.requireNonNull(visuals);
            return this;
        }

        public Tier build() {
            return new Tier(name, maxRPM, maxSU, shaftColor, cogwheelColor, displayName, specialized, components, visuals, legacyLevel);
        }
    }
}
