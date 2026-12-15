// Create Tiers - KubeJS server recipe example
//
// Put custom progression recipes in kubejs/server_scripts.
// Use with startup_scripts/example.js.

ServerEvents.recipes(event => {
    // The Advanced water wheel fallback consumes the generated Advanced shaft.
    event.shapeless('createtiers:shaft_basic', ['create:shaft', 'minecraft:copper_ingot'])
    event.shapeless('createtiers:shaft_advanced', ['create:shaft', 'minecraft:iron_ingot'])

    // The large wheel upgrade is authorized with defaultRecipe: false.
    const advancedWheel = CreateTiers.tieredItem('create:large_water_wheel', 'advanced')

    event.shaped(advancedWheel, [
        'ABA',
        'BCB',
        'ABA'
    ], {
        A: 'minecraft:diamond',
        B: 'create:precision_mechanism',
        C: 'create:large_water_wheel'
    })

    // tieredItem(...) creates a fresh output stack. It does not automatically
    // copy arbitrary NBT/components from the C input. If your recipe must
    // preserve input data, implement that copy explicitly in the custom recipe logic.
})
