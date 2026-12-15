// Run in a disposable instance with actual Rhino startup bindings.
CreateTiers.registerTier('old_call', 3, 64, 256, 0xabcdef, 'Old call')
if (CreateTiers.getTierByLevel(3).getMaxRPM() !== 64) throw Error('Legacy limits shifted')
CreateTiers.registerTiers([{
  name: 'parts_test', maxRPM: 2048, maxSU: 8192, level: 4,
  visuals: {
    parts: {
      shaft: { texture: 'minecraft:block/iron_block', tint: false },
      cogwheel: { texture: 'minecraft:block/gold_block', tint: false }
    },
    components: {
      'create:mechanical_mixer': {
        body: { materials: { Top: { texture: 'minecraft:block/lapis_block' } } },
        blade: { color: 0xff6600, materials: { MixerCenter: { tint: false } } },
        pole: { model: 'minecraft:block/diamond_block' }
      },
      'create:water_wheel': { wheel: { model: 'minecraft:block/emerald_block' } },
      'create:large_water_wheel': { wheel: { materials: { metal: { color: 0x3366ff } } } }
    }
  }
}])
CreateTiers.registerTierUpgrade('create:mechanical_mixer', 'parts_test', false)
CreateTiers.registerTierUpgrade('create:water_wheel', 'parts_test', false)
CreateTiers.registerTierUpgrade('create:large_water_wheel', 'parts_test', false)
