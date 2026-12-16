// Copy into kubejs/startup_scripts. Use matching definitions on client and server.
CreateTiers.registerTiers([
  { name: 'mill_drive', displayName: 'Mill Drive', maxRPM: 256, maxSU: 8192, shaftColor: 0x298a86,
    visuals: { components: {
      'createtiers:mechanical_transmission': {
        input_gear: { materials: { sleeve_band: { color: 0xe99039 } } }
      }
    } }
  },
  { name: 'mill_tools', displayName: 'Mill Tools', maxRPM: 128, maxSU: 2048, shaftColor: 0xc47d45 }
])

CreateTiers.registerTransformer({
  name: 'mill_reducer',
  inputTier: 'mill_drive', outputTier: 'mill_tools',
  ratio: 0.5, maxTransferSU: 1024, efficiency: 0.8,
  allowReverse: true, redstoneControl: true,
  overloadBehavior: 'trip', autoRestart: false
})
