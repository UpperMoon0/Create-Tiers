// Standalone startup example. Four clutches and six reversible cartridges.
CreateTiers.registerTiers([
  { name: 'basic', displayName: 'Basic', maxRPM: 64, maxSU: 1024, shaftColor: 0x9d9182 },
  { name: 'advanced', displayName: 'Advanced', maxRPM: 128, maxSU: 4096, shaftColor: 0xcc7733 },
  { name: 'elite', displayName: 'Elite', maxRPM: 256, maxSU: 8192, shaftColor: 0x28a797 },
  { name: 'ultimate', displayName: 'Ultimate', maxRPM: 512, maxSU: 16384, shaftColor: 0xd5b34c }
])

// Optional. Remove the direct Basic ↔ Ultimate connection in both directions.
// CreateTiers.configureTransformers({excludePairs: [['basic', 'ultimate']]})
