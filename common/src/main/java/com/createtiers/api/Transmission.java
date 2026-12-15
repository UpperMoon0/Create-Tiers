package com.createtiers.api;

import net.minecraft.resources.ResourceLocation;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** A replaceable cartridge. Ratio is signed-output magnitude / input magnitude. */
public record Transmission(String name, Tier input, Tier output, double ratio, int maxTransferSU,
                           double efficiency, boolean allowReverse, boolean trip, boolean autoRestart,
                           boolean redstoneControl, boolean defaultRecipe) {
    private static final Map<String, Transmission> PROFILES = new LinkedHashMap<>();
    private static final Set<String> FIELDS = Set.of("name", "inputTier", "outputTier", "ratio",
            "maxTransferSU", "efficiency", "allowReverse", "overloadBehavior", "autoRestart",
            "redstoneControl", "defaultRecipe");

    public Transmission {
        if (name == null || !name.matches("[a-z0-9_]+") || input == null || output == null)
            throw new IllegalArgumentException("Expected a lowercase transmission name and two registered tiers");
        if (!Double.isFinite(ratio) || ratio <= 0 || !Double.isFinite(1 / ratio)
                || !(efficiency > 0 && efficiency <= 1) || maxTransferSU <= 0
                || maxTransferSU > Math.min(input.getMaxSU(), output.getMaxSU()))
            throw new IllegalArgumentException("Invalid ratio, efficiency or transfer rating for " + name);
    }

    public String clutchId() { return "transmission_input_" + input.getName(); }
    public String cartridgeId() { return "transmission_cartridge_" + name; }

    public static synchronized Collection<Transmission> all() { return List.copyOf(PROFILES.values()); }
    static synchronized void clear() { PROFILES.clear(); }

    public static synchronized void register(Map<?, ?> fields) {
        if (TierRegistry.isFrozen()) throw new IllegalStateException("Register transmissions during startup");
        for (var key : fields.keySet())
            if (!(key instanceof String field) || !FIELDS.contains(field))
                throw new IllegalArgumentException("Unknown transformer field " + key);
        Tier in = tier(fields.get("inputTier")), out = tier(fields.get("outputTier"));
        double limit = number(fields, "maxTransferSU", Math.min(in.getMaxSU(), out.getMaxSU()));
        if (limit != (int) limit) throw new IllegalArgumentException("Expected whole maxTransferSU");
        Object mode = fields.containsKey("overloadBehavior") ? fields.get("overloadBehavior") : "overstress";
        if (!"trip".equals(mode) && !"overstress".equals(mode))
            throw new IllegalArgumentException("Expected trip or overstress");
        var profile = new Transmission(fields.get("name") instanceof String s ? s : null, in, out,
                number(fields, "ratio", (double) out.getMaxRPM() / in.getMaxRPM()), (int) limit,
                number(fields, "efficiency", 1), flag(fields, "allowReverse", false), mode.equals("trip"),
                flag(fields, "autoRestart", true), flag(fields, "redstoneControl", true),
                flag(fields, "defaultRecipe", true));
        if (PROFILES.putIfAbsent(profile.name, profile) != null)
            throw new IllegalArgumentException("Duplicate transmission " + profile.name);
    }

    private static Tier tier(Object value) {
        if (value instanceof String s) {
            var id = ResourceLocation.tryParse(s.contains(":") ? s : "createtiers:" + s);
            if (id != null && TierRegistry.get(id) != null) return TierRegistry.get(id);
        }
        throw new IllegalArgumentException("Register tier before transformer: " + value);
    }

    private static double number(Map<?, ?> fields, String key, double fallback) {
        if (!fields.containsKey(key)) return fallback;
        if (fields.get(key) instanceof Number n && Double.isFinite(n.doubleValue())) return n.doubleValue();
        throw new IllegalArgumentException("Expected finite number for " + key);
    }

    private static boolean flag(Map<?, ?> fields, String key, boolean fallback) {
        if (!fields.containsKey(key)) return fallback;
        if (fields.get(key) instanceof Boolean b) return b;
        throw new IllegalArgumentException("Expected boolean for " + key);
    }

    public record Flow(float rpm, float available, float draw, boolean overload) {}

    /** Absolute SU at the output, billed once at the input. Never add the previous bill twice. */
    public Flow plan(boolean reverse, float rpm, float capacity, float stress, float previousBill, float demand) {
        Tier source = reverse ? output : input;
        Tier target = reverse ? input : output;
        if ((reverse && !allowReverse) || rpm == 0 || !Float.isFinite(rpm) || Math.abs(rpm) > source.getMaxRPM()
                || !Float.isFinite(capacity) || !Float.isFinite(stress) || !Float.isFinite(previousBill)
                || !Float.isFinite(demand) || demand < 0) return new Flow(0, 0, 0, true);
        float speed = (float) Math.copySign(Math.min(target.getMaxRPM(),
                Math.abs(rpm) * (reverse ? 1 / ratio : ratio)), rpm);
        double spare = Math.max(0, Math.min(capacity, source.getMaxSU()) - Math.max(0, stress - previousBill));
        float available = (float) Math.min(maxTransferSU, spare * efficiency);
        if (speed == 0 || !Float.isFinite(available / Math.abs(speed))
                || (demand <= available && !Float.isFinite((float) (demand / efficiency / Math.abs(rpm)))))
            return new Flow(0, 0, 0, true);
        boolean overload = demand > available;
        return new Flow(speed, available, overload ? 0 : (float) (demand / efficiency), overload);
    }
}
