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
      'createtiers:mechanical_transmission': {
        input_gear: {materials:{sleeve_band:{texture:'minecraft:block/emerald_block'}}}
      },
      'create:crushing_wheel': {
        'create:block/crushing_wheel/block': {materials:{plates:{color:0xff7733}}},
        inventory: {materials:{plates:{color:0xff7733}}}
      },
      'create:hose_pulley': {
        'create:block/hose_pulley/hose_coil': {materials:{'2':{color:0x44ccff}}},
        'create:block/hose_pulley/rope': {materials:{'5':{color:0x44ccff}}},
        'create:block/hose_pulley/rope_half': {materials:{'5':{color:0x44ccff}}},
        inventory: {materials:{'2':{color:0x44ccff}}}
      },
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

CreateTiers.registerTierUpgrade('create:crushing_wheel','parts_test',false)
CreateTiers.registerTierUpgrade('create:hose_pulley','parts_test',false)

CreateTiers.registerTransformer({name:'test_reducer', inputTier:'parts_test', outputTier:'old_call',
  ratio:0.5, maxTransferSU:256, efficiency:0.8})

CreateTiers.registerTransformer({name:'test_latch', inputTier:'parts_test', outputTier:'old_call',
  ratio:1, maxTransferSU:128, overloadBehavior:'trip', autoRestart:false,
  redstoneControl:false, allowReverse:true, defaultRecipe:false})
