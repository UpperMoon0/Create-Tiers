CreateTiers.registerTiers([{
  name: 'foundry', maxRPM: 2048, maxSU: 8192,
  visuals: {
    components: {
      'create:crushing_wheel': {
        'create:block/crushing_wheel/block': { materials: { plates: { color: 0xff7733 } } },
        inventory: { materials: { plates: { color: 0xff7733 } } }
      },
      'create:hose_pulley': {
        'create:block/hose_pulley/hose_coil': { materials: { '2': { color: 0x44ccff } } },
        'create:block/hose_pulley/rope': { materials: { '5': { color: 0x44ccff } } },
        'create:block/hose_pulley/rope_half': { materials: { '5': { color: 0x44ccff } } },
        inventory: { materials: { '2': { color: 0x44ccff } } }
      }
    }
  }
}])
CreateTiers.registerTierUpgrade('create:crushing_wheel', 'foundry')
CreateTiers.registerTierUpgrade('create:hose_pulley', 'foundry')
