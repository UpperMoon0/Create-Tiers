// Copy into kubejs/startup_scripts/ in a fresh pack and restart.
// In an existing pack, merge visuals into a tier and reuse its upgrade registrations.
CreateTiers.registerTiers([{
  name: 'workshop', maxRPM: 1024, maxSU: 8192,
  visuals: {
    parts: {
      shaft: { texture: 'minecraft:block/iron_block', tint: false },
      cogwheel: { texture: 'minecraft:block/gold_block', tint: false }
    },
    components: {
      'create:mechanical_mixer': {
        blade: { color: 0xff6600, materials: { MixerCenter: { tint: false } } },
        body: { materials: { Top: { texture: 'minecraft:block/lapis_block' } } }
      },
      'create:water_wheel': { wheel: { color: 0x4488ff } },
      'create:large_water_wheel': { wheel: { materials: { metal: { color: 0xff6600 } } } }
    }
  }
}])
CreateTiers.registerTierUpgrade('create:mechanical_mixer', 'workshop')
CreateTiers.registerTierUpgrade('create:water_wheel', 'workshop')
CreateTiers.registerTierUpgrade('create:large_water_wheel', 'workshop')
