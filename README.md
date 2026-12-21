# Create Tiers

Give Create machines and transmission components configurable speed and stress limits. Pack authors can generate new components or add tiers to existing Create blocks.

**Max RPM** limits the speed of an individual component. **Max SU** caps the whole connected network. The lowest tier cap wins. Untiered components keep Create’s normal speed limit.

[Downloads](https://github.com/UpperMoon0/Create-Tiers/releases) · [Documentation](docs/README.md) · [Changelog](CHANGELOG.md) · [Discord](https://discord.gg/4vD9WuT2As)

## Pack-author quick start

**New in 0.4.0** — [Java addons](docs/addons.md) can generate components for your pack’s tiers. With [Create: Additional Logistics 1.4.5](docs/addons.md#create-additional-logistics-145), lazy shafts, flexible shafts, lazy cogwheels and package accelerators are eligible automatically. Supply your own recipes. Read the [migration guide](docs/migration.md#addon-families-in-040) before changing installed addons.

**Updating from before 0.3.5?** Ordinary tiers with shafts gain reversible [transmissions](docs/transmissions.md) by default. Choose your pairings [before opening an existing world](docs/migration.md#transmissions-in-035).

The mod ships without preset tiers. To try the examples in a fresh instance, copy [examples/kubejs](examples/kubejs) into your Minecraft instance as `kubejs`. Install matching startup scripts on the client and server and restart both.

Craft a Create shaft with an iron ingot, then combine the Advanced shaft with a regular water wheel. See the [quick start](docs/getting-started.md) to define your own tiers.

## Supported versions and dependencies

| Minecraft | Loader | Create dependency target | Java | KubeJS scripting baseline |
| --- | --- | --- | --- | --- |
| 1.20.1 | Forge 47.4.16 baseline | Create 6.0.8 | Java 17 | KubeJS `2001.6.5-build.16` |
| 1.21.1 | NeoForge 21.1.228 baseline | Create 6.0.10 | Java 21 | KubeJS `2101.7.2-build.363` |

Create is required. **KubeJS is the supported script configuration route** for pack authors; another mod may instead register tiers during initialization through the Java API. **Jade is optional** and only adds tier information to its existing Create tooltip.

The versions above are the configured dependency targets. See [TESTING.md](TESTING.md) for exact-build Java/Minecraft acceptance and pack compatibility limits; this table does not record completed runtime verification. Do not assume a different Create minor version has identical internal behavior just because the loader accepts it.

## Guides

| I want to… | Start here |
| --- | --- |
| Understand tier limits in game | [Gameplay](docs/gameplay.md) |
| Drive a second network at a different speed | [Mechanical transmissions](docs/transmissions.md) |
| Build a progression system | [KubeJS API](docs/tiers.md) · [Upgrades and recipes](docs/upgrades.md) |
| Customize models or integrate an addon | [Visual resources](docs/visuals.md) · [Java adapters](docs/addons.md) |
| Maintain a world | [Migration](docs/migration.md) · [Schematicannon recovery](docs/recovery.md) |
| Build or test the mod | [Developer guide](TESTING.md) |

## Compatibility credit

Thanks to [@MoonScenty](https://github.com/MoonScenty) for creating [CreateTiersEngineCompat](https://github.com/MoonScenty/CreateTiersEngineCompat), sharing the tiered-shaft belt/Steam-Engine compatibility work, and explicitly giving permission for that work to be integrated or adapted into Create Tiers. The final compatibility implementation in Create Tiers is native and independently maintained; this credit acknowledges the reference work and permission rather than implying the current code is a direct copy.

## License

MIT. See [LICENSE](LICENSE) for the full text.
