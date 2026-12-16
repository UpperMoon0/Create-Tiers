package com.createtiers.api;

import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** A replaceable cartridge. Ratio is signed-output magnitude / input magnitude. */
public record Transmission(String name, Tier input, Tier output, double ratio, int maxTransferSU,
                           double efficiency, boolean allowReverse, boolean trip, boolean autoRestart,
                           boolean redstoneControl, boolean defaultRecipe, boolean generated) {
    public Transmission(String name, Tier input, Tier output, double ratio, int maxTransferSU,
                        double efficiency, boolean allowReverse, boolean trip, boolean autoRestart,
                        boolean redstoneControl, boolean defaultRecipe) {
        this(name, input, output, ratio, maxTransferSU, efficiency, allowReverse, trip, autoRestart,
                redstoneControl, defaultRecipe, false);
    }

    private static final Map<String, Transmission> PROFILES = new LinkedHashMap<>();
    private static final Set<Set<Tier>> EXCLUDED = new HashSet<>();
    private static boolean automatic = true;
    private static boolean includeSpecialized;
    private static List<Transmission> resolved;
    private static List<Transmission> orientations;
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

    public static synchronized Collection<Transmission> all() {
        return resolved == null ? List.copyOf(PROFILES.values()) : resolved;
    }

    /** Both mounting choices for auto cartridges, but only one physical item per pair. */
    public static synchronized Collection<Transmission> installations() {
        return orientations == null ? all() : orientations;
    }

    public boolean flipped() { return generated() && input.getName().compareTo(output.getName()) > 0; }
    public String modelKey() { return cartridgeId() + (flipped() ? "/flipped" : ""); }

    public Transmission opposite() {
        if (!generated()) return null;
        return autoProfile(name, output, input);
    }

    private static Transmission autoProfile(String name, Tier in, Tier out) {
        return new Transmission(name, in, out, (double) out.getMaxRPM() / in.getMaxRPM(),
                Math.min(in.getMaxSU(), out.getMaxSU()), 1, true, false, true, true, true, true);
    }

    private static String encode(String name) {
        return name.replace("_", "_u").replace("-", "_h").replace(".", "_d").replace("/", "_s");
    }

    public static synchronized void configure(Map<?, ?> fields) {
        requireOpen();
        for (var key : fields.keySet())
            if (!Set.of("automatic", "includeSpecialized", "excludePairs").contains(key))
                throw new IllegalArgumentException("Unknown transformer option " + key);
        boolean enabled = flag(fields, "automatic", true);
        boolean specialized = flag(fields, "includeSpecialized", false);
        var excluded = new HashSet<Set<Tier>>();
        if (fields.containsKey("excludePairs")) {
            if (!(fields.get("excludePairs") instanceof List<?> pairs))
                throw new IllegalArgumentException("Expected excludePairs array");
            for (var value : pairs) {
                if (!(value instanceof List<?> pair) || pair.size() != 2)
                    throw new IllegalArgumentException("Expected two tier IDs per excluded pair");
                excluded.add(Set.of(tier(pair.get(0)), tier(pair.get(1))));
            }
        }
        automatic = enabled;
        includeSpecialized = specialized;
        EXCLUDED.clear();
        EXCLUDED.addAll(excluded);
    }

    /** Resolve once before block registration, after startup scripts have declared their overrides. */
    public static synchronized void resolve() {
        if (resolved != null) return;
        var profiles = new ArrayList<>(PROFILES.values());
        var mounts = new ArrayList<>(profiles);
        var claimed = new HashSet<>(EXCLUDED);
        for (var p : profiles)
            if (p.input != p.output) claimed.add(Set.of(p.input, p.output));
        if (automatic) {
            var tiers = TierRegistry.getAllTiers().stream()
                    .filter(t -> t.generates(TierComponentFamily.SHAFTS))
                    .filter(t -> includeSpecialized || !t.isSpecialized())
                    .sorted(Comparator.comparing(Tier::getName)).toList();
            for (int i = 0; i < tiers.size(); i++) {
                var in = tiers.get(i);
                for (int j = i + 1; j < tiers.size(); j++) {
                    var out = tiers.get(j);
                    if (claimed.contains(Set.of(in, out))) continue;
                    String id = "auto_" + encode(in.getName()) + "__" + encode(out.getName());
                    while (PROFILES.containsKey(id)) id += "_";
                    var profile = autoProfile(id, in, out);
                    profiles.add(profile);
                    mounts.add(profile);
                    mounts.add(profile.opposite());
                }
            }
        }
        resolved = List.copyOf(profiles);
        orientations = List.copyOf(mounts);
    }

    static synchronized void unresolve() {
        resolved = null;
        orientations = null;
    }

    static synchronized void clear() {
        unresolve();
        PROFILES.clear();
        automatic = true;
        includeSpecialized = false;
        EXCLUDED.clear();
    }

    private static void requireOpen() {
        if (resolved != null || TierRegistry.isFrozen())
            throw new IllegalStateException("Register transmissions during startup");
    }

    public static synchronized void register(Map<?, ?> fields) {
        requireOpen();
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

    public record Flow(float rpm, float available, float draw, boolean overload) {
        // Keep raw generation independent of the network cap so removing a weak member restores capacity.
        public Flow limitedBy(float tierLimit, float demand) {
            if (tierLimit >= available) return this;
            boolean stalled = overload || tierLimit == 0 || demand > tierLimit;
            return new Flow(rpm, tierLimit, stalled ? 0 : draw, stalled);
        }
    }

    /** Price the demand at the resulting speed, including the destination network's tier cap. */
    public Flow settle(Flow offer, float inputRPM, float destinationCapacity, float demand) {
        float available = Math.min(offer.available(), destinationCapacity);
        if (offer.rpm() == 0 || !Float.isFinite(available) || !Float.isFinite(demand) || demand < 0
                || (demand <= available && !Float.isFinite((float) (demand / efficiency / Math.abs(inputRPM)))))
            return new Flow(0, 0, 0, true);
        boolean overload = demand > available || (offer.available() > 0 && available == 0);
        return new Flow(offer.rpm(), available, overload ? 0 : (float) (demand / efficiency), overload);
    }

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
        if (speed == 0 || !Float.isFinite(available / Math.abs(speed)))
            return new Flow(0, 0, 0, true);
        var offer = new Flow(speed, available, 0, false);
        return demand == 0 ? offer : settle(offer, rpm, available, demand);
    }
}
