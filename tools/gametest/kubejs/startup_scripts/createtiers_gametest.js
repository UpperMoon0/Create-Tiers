// Dedicated runtime fixture for Create Tiers GameTests.
// Loaded before block registration so native tier blocks exist exactly as they do in a real KubeJS-configured pack.
CreateTiers.registerTierStyled(
    'gametest_native',
    1024,
    4096,
    0x66CCFF,
    0x44AAEE,
    'GameTest Native'
)

CreateTiers.registerTierUpgrade(
    'create:shaft',
    'gametest_native'
)

CreateTiers.registerTierUpgrade('create:rotation_speed_controller', 'gametest_native')

// Native registry coverage for independent limits and selective component generation.
CreateTiers.registerTiers([
    { name: 'gametest_attached_only', maxRPM: 128, maxSU: 8192, specialized: true, components: [],
      visuals: {
        parts: { cogwheel: { texture: 'minecraft:block/gold_block' } },
        components: { 'create:mechanical_mixer': { blade: { color: 0xff6600, materials: { MixerCenter: { tint: false } } } } }
      }
    },
    { name: 'gametest_shaft_only', level: 1, maxRPM: 1024, maxSU: 8192, components: ['shafts'] },
    { name: 'gametest_cog_only', maxRPM: 1024, maxSU: 12288, components: ['cogwheels'] },
    { name: 'gametest_controls_only', maxRPM: 1024, maxSU: 16384, components: ['gearboxes', 'controls'] }
])
CreateTiers.registerTierUpgrade('create:shaft', 'gametest_attached_only', false)

CreateTiers.registerTierUpgrade('ct_adapter_fixture:relay', 'gametest_native', false)

CreateTiers.registerTransformer({
    name: 'test_reducer', inputTier: 'gametest_native', outputTier: 'gametest_shaft_only',
    ratio: 0.5, efficiency: 0.8, maxTransferSU: 512, allowReverse: true
})

CreateTiers.registerTransformer({
    name: 'test_trip', inputTier: 'gametest_native', outputTier: 'gametest_shaft_only',
    ratio: 1, maxTransferSU: 512, overloadBehavior: 'trip', autoRestart: false, defaultRecipe: false
})

CreateTiers.registerTiers([
    {name: 'test_bottleneck', maxRPM: 256, maxSU: 256, specialized: true, components: ['shafts']},
    {name: 'auto_low', maxRPM: 512, maxSU: 2048, components: ['shafts']}
])
CreateTiers.configureTransformers({excludePairs: [['auto_low', 'gametest_shaft_only']]})
