"""Validate the actual Forge production JAR, not a mapped development classpath."""
from __future__ import annotations

import argparse
import hashlib
import json
from pathlib import Path
import re
import sys
import tempfile
import zipfile

CONFIG = "createtiers.mixins.json"
REFMAP = "createtiers-refmap.json"
MIXIN = "com/createtiers/mixin/TierUpgradeBlockDropsMixin"
MODEL_MIXIN = "com/createtiers/mixin/ModelManagerMixin"
BELT_MIXIN = "com/createtiers/mixin/BeltSlicerMixin"
INVENTORY = "net/minecraft/world/entity/player/Inventory"
INVENTORY_DESCRIPTOR = "(Lnet/minecraft/world/item/ItemStack;)V"
INVENTORY_SELECTOR = f"L{INVENTORY};placeItemBackInInventory{INVENTORY_DESCRIPTOR}"
BLOCK = "net/minecraft/world/level/block/Block"
MODEL_MANAGER = "net/minecraft/client/resources/model/ModelManager"
DROP_OWNER = "net/minecraft/world/level/block/state/BlockBehaviour$BlockStateBase"
DROP_DESCRIPTOR = "(Lnet/minecraft/world/level/storage/loot/LootParams$Builder;)Ljava/util/List;"
DROP_SELECTOR = "getDrops" + DROP_DESCRIPTOR
RELOAD_DESCRIPTOR = ("(Lnet/minecraft/server/packs/resources/PreparableReloadListener$PreparationBarrier;"
                     "Lnet/minecraft/server/packs/resources/ResourceManager;"
                     "Lnet/minecraft/util/profiling/ProfilerFiller;"
                     "Lnet/minecraft/util/profiling/ProfilerFiller;"
                     "Ljava/util/concurrent/Executor;Ljava/util/concurrent/Executor;)"
                     "Ljava/util/concurrent/CompletableFuture;")

# Create's own method names are not remapped, but its Minecraft overrides
# and calls to vanilla members are. Verify both namespaces and match the
# exact inherited declaration in ForgeGradle's generated mapping file.
MIXIN_PREFIX = "com/createtiers/mixin/"
CREATE_PREFIX = "com/simibubi/create/"
BLOCK_BEHAVIOUR = "net/minecraft/world/level/block/state/BlockBehaviour"
LEVEL = "net/minecraft/world/level/Level"
LEVEL_WRITER = "net/minecraft/world/level/LevelWriter"
STATE = "Lnet/minecraft/world/level/block/state/BlockState;"
POS = "Lnet/minecraft/core/BlockPos;"
BLOCK_CHANGE = "(" + STATE + "L" + LEVEL + ";" + POS + STATE + "Z)V"
BLOCK_USE = ("(" + STATE + "L" + LEVEL + ";" + POS
             + "Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/InteractionHand;"
             "Lnet/minecraft/world/phys/BlockHitResult;)Lnet/minecraft/world/InteractionResult;")
BELT = CREATE_PREFIX + "content/kinetics/belt/BeltBlock"
ENGINE = CREATE_PREFIX + "content/kinetics/steamEngine/SteamEngineBlock"
# mixin, named selector, runtime owner, vanilla mapping owner, method, descriptor
OVERRIDE_SELECTORS = (
    ("KineticNetworkMixin", "L" + LEVEL + ";getBlockEntity(" + POS + ")Lnet/minecraft/world/level/block/entity/BlockEntity;",
     LEVEL, LEVEL, "getBlockEntity", "(" + POS + ")Lnet/minecraft/world/level/block/entity/BlockEntity;"),
    ("TierContraptionMixin", "L" + BLOCK + ";dropResources(" + STATE
     + "Lnet/minecraft/world/level/LevelAccessor;" + POS + "Lnet/minecraft/world/level/block/entity/BlockEntity;)V",
     BLOCK, BLOCK, "dropResources", "(" + STATE + "Lnet/minecraft/world/level/LevelAccessor;" + POS
     + "Lnet/minecraft/world/level/block/entity/BlockEntity;)V"),
    ("SchematicJournalServerMixin", "stopServer", "net/minecraft/server/MinecraftServer",
     "net/minecraft/server/MinecraftServer", "stopServer", "()V"),
    ("PoweredShaftBlockMixin", "tick", CREATE_PREFIX + "content/kinetics/steamEngine/PoweredShaftBlock",
     BLOCK_BEHAVIOUR, "tick", "(" + STATE + "Lnet/minecraft/server/level/ServerLevel;" + POS
     + "Lnet/minecraft/util/RandomSource;)V"),
    ("SteamEngineBlockMixin", "onPlace", ENGINE, BLOCK_BEHAVIOUR, "onPlace", BLOCK_CHANGE),
    ("SteamEngineBlockMixin", "onRemove", ENGINE, BLOCK_BEHAVIOUR, "onRemove", BLOCK_CHANGE),
    ("BeltBlockMixin", "getDrops", BELT, BLOCK_BEHAVIOUR, "getDrops",
     "(" + STATE + "Lnet/minecraft/world/level/storage/loot/LootParams$Builder;)Ljava/util/List;"),
    ("BeltBlockMixin", "onRemove", BELT, BLOCK_BEHAVIOUR, "onRemove", BLOCK_CHANGE),
    ("BeltTieredShaftInteractionMixin", "use", BELT, BLOCK_BEHAVIOUR, "use", BLOCK_USE),
    ("GirderBlockTieredShaftMixin", "use", CREATE_PREFIX + "content/decoration/girder/GirderBlock",
     BLOCK_BEHAVIOUR, "use", BLOCK_USE),
    ("SafeBlockEntityRendererTierAccentMixin", "render",
     CREATE_PREFIX + "foundation/blockEntity/renderer/SafeBlockEntityRenderer",
     "net/minecraft/client/renderer/blockentity/BlockEntityRenderer", "render",
     "(Lnet/minecraft/world/level/block/entity/BlockEntity;FLcom/mojang/blaze3d/vertex/PoseStack;"
     "Lnet/minecraft/client/renderer/MultiBufferSource;II)V"),
    ("BeltBlockMixin", "L" + LEVEL + ";removeBlockEntity(" + POS + ")V",
     LEVEL, LEVEL, "removeBlockEntity", "(" + POS + ")V"),
    ("BeltBlockMixin", "L" + LEVEL + ";setBlock(" + POS + STATE + "I)Z",
     LEVEL, LEVEL, "setBlock", "(" + POS + STATE + "I)Z"),
    ("BeltConnectorItemMixin", "L" + LEVEL + ";destroyBlock(" + POS + "Z)Z",
     LEVEL, LEVEL_WRITER, "destroyBlock", "(" + POS + "Z)Z"),
)


def require(condition: bool, message: str) -> None:
    if not condition:
        raise ValueError(message)


def unique_entry(archive: zipfile.ZipFile, name: str) -> bytes:
    matches = [entry for entry in archive.infolist() if entry.filename == name]
    require(len(matches) == 1, f"expected exactly one {name}, found {len(matches)}")
    return archive.read(matches[0])


def manifest_attributes(raw: bytes) -> dict[str, str]:
    # Continuations append bytes to the previous attribute; only the main
    # section contains the launch manifest's MixinConfigs.
    lines: list[bytes] = []
    for line in raw.splitlines():
        if not line:
            break
        if line.startswith(b" "):
            require(bool(lines), "manifest continuation without an attribute")
            lines[-1] += line[1:]
        else:
            lines.append(line)
    attrs: dict[str, str] = {}
    for line in lines:
        key, sep, value = line.decode("utf-8").partition(": ")
        require(bool(sep), f"malformed manifest line: {line!r}")
        key = key.lower()
        require(key not in attrs, f"duplicate manifest attribute: {key}")
        attrs[key] = value
    return attrs


def check_mapping(mappings: dict, mixin: str, selector: str, owner: str,
                  descriptor: str) -> str:
    entries = mappings.get(mixin)
    require(isinstance(entries, dict), f"missing mapping class {mixin}")
    mapped = entries.get(selector)
    # Mixin AP stores a member reference in the Forge SRG namespace. Some
    # references include the owner; either form must match the full descriptor.
    pattern = rf"(?:L{re.escape(owner)};)?m_[0-9]+_{re.escape(descriptor)}"
    require(isinstance(mapped, str) and re.fullmatch(pattern, mapped) is not None,
            f"{mixin}: unusable SRG mapping for {selector}: {mapped!r}")
    return mapped


def read_generated_mappings(path: Path) -> dict[tuple[str, str, str], str]:
    """Read ForgeGradle's named-to-SRG TSRG/TSRG2 or SRG output."""
    result = {}
    owner = None
    for line in path.read_text(encoding="utf-8").splitlines():
        if not line.strip() or line.startswith(("tsrg2 ", "#")):
            continue
        parts = line.split()
        if parts[0] == "MD:" and len(parts) == 5:
            source_owner, name = parts[1].rsplit("/", 1)
            dest_owner, mapped = parts[3].rsplit("/", 1)
            result[source_owner, name, parts[2]] = f"L{dest_owner};{mapped}{parts[4]}"
        elif line.startswith("\t\t"):
            continue
        elif line.startswith("\t"):
            if owner is not None and len(parts) >= 3 and parts[1].startswith("("):
                source_owner, dest_owner = owner
                result[source_owner, parts[0], parts[1]] = f"L{dest_owner};{parts[2]}{parts[1]}"
        elif len(parts) >= 2 and parts[0] not in ("CL:", "FD:", "PK:"):
            owner = parts[0], parts[1]
    require(bool(result), f"no method mappings in {path}")
    return result


def validate_generated_mapping(mappings: dict, owner: str, name: str, descriptor: str, mapped: str) -> None:
    expected = mappings.get((owner, name, descriptor))
    require(expected is not None, f"ForgeGradle mappings lack {owner}.{name}{descriptor}")
    # Mixin may emit a member reference with or without its owning class.
    require(mapped == expected or mapped == expected.split(";", 1)[1],
            f"{owner}.{name}{descriptor}: refmap {mapped!r} differs from generated mapping {expected!r}")


def verify(path: Path, mapping_path: Path | None = None) -> str:
    generated = read_generated_mappings(mapping_path) if mapping_path else None
    with zipfile.ZipFile(path) as archive:
        manifest = manifest_attributes(unique_entry(archive, "META-INF/MANIFEST.MF"))
        require(CONFIG in {value.strip() for value in manifest.get("mixinconfigs", "").split(",")},
                f"manifest MixinConfigs does not declare {CONFIG}")
        config = json.loads(unique_entry(archive, CONFIG))
        require(config.get("refmap") == REFMAP, f"config must declare {REFMAP}")
        require(config.get("package") == "com.createtiers.mixin", "wrong mixin package")
        require("TierUpgradeBlockDropsMixin" in config.get("mixins", []),
                "TierUpgradeBlockDropsMixin missing from common mixins")
        require("ModelManagerMixin" in config.get("client", []),
                "ModelManagerMixin missing from client mixins")
        unique_entry(archive, MIXIN + ".class")
        unique_entry(archive, MODEL_MIXIN + ".class")
        require("BeltSlicerMixin" in config.get("mixins", []),
                "BeltSlicerMixin missing from common mixins")
        unique_entry(archive, BELT_MIXIN + ".class")
        refmap = json.loads(unique_entry(archive, REFMAP))
        mappings = refmap.get("mappings")
        data = refmap.get("data")
        require(isinstance(mappings, dict), "missing default refmap mappings")
        require(isinstance(data, dict) and isinstance(data.get("searge"), dict),
                "missing Forge searge namespace")
        srg = data["searge"]
        default = check_mapping(mappings, MIXIN, DROP_SELECTOR, DROP_OWNER, DROP_DESCRIPTOR)
        require(default == check_mapping(srg, MIXIN, DROP_SELECTOR, DROP_OWNER, DROP_DESCRIPTOR),
                "default and Forge namespace disagree on BlockStateBase.getDrops")
        if generated is not None:
            validate_generated_mapping(generated, DROP_OWNER, "getDrops", DROP_DESCRIPTOR, default)
        default = check_mapping(mappings, MODEL_MIXIN, "reload", MODEL_MANAGER, RELOAD_DESCRIPTOR)
        require(default == check_mapping(srg, MODEL_MIXIN, "reload", MODEL_MANAGER, RELOAD_DESCRIPTOR),
                "default and Forge namespace disagree on ModelManager.reload")
        if generated is not None:
            validate_generated_mapping(generated, MODEL_MANAGER, "reload", RELOAD_DESCRIPTOR, default)
        default = check_mapping(mappings, BELT_MIXIN, INVENTORY_SELECTOR, INVENTORY, INVENTORY_DESCRIPTOR)
        require(default == check_mapping(srg, BELT_MIXIN, INVENTORY_SELECTOR, INVENTORY, INVENTORY_DESCRIPTOR),
                "default and Forge namespace disagree on Inventory.placeItemBackInInventory")
        if generated is not None:
            validate_generated_mapping(generated, INVENTORY, "placeItemBackInInventory", INVENTORY_DESCRIPTOR, default)
        for name, selector, target, declaration, method, desc in OVERRIDE_SELECTORS:
            mixin = MIXIN_PREFIX + name
            require(name in config.get("mixins", []) or name in config.get("client", []),
                    f"{name} missing from mixin config")
            unique_entry(archive, mixin + ".class")
            default = check_mapping(mappings, mixin, selector, target, desc)
            require(default == check_mapping(srg, mixin, selector, target, desc),
                    f"default and Forge namespace disagree on {name}.{selector}")
            if generated is not None:
                # The refmap intentionally names the actual Create override
                # or invocation owner, not its Minecraft declaring ancestor.
                validate_generated_mapping(generated, declaration, method, desc, default.removeprefix(f"L{target};"))
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def verify_stripped_control(path: Path, mapping_path: Path | None = None) -> None:
    """A deliberately stripped copy of this actual candidate must be rejected."""
    with tempfile.TemporaryDirectory(prefix="ct-forge-negative-") as directory:
        stripped = Path(directory) / path.name
        with zipfile.ZipFile(path) as original, zipfile.ZipFile(stripped, "w") as target:
            for entry in original.infolist():
                if entry.filename != REFMAP:
                    target.writestr(entry, original.read(entry))
        try:
            verify(stripped, mapping_path)
        except ValueError as exc:
            require(f"expected exactly one {REFMAP}, found 0" in str(exc),
                    f"Stripped candidate failed for an unrelated reason: {exc}")
            return
        raise ValueError("Verifier accepted deliberately stripped candidate")


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("archive", type=Path)
    parser.add_argument("--mappings", type=Path, help="ForgeGradle named-to-SRG output for exact member verification")
    parser.add_argument("--negative-control", action="store_true", help="Verify a stripped temporary copy is rejected")
    args = parser.parse_args()
    try:
        digest = verify(args.archive, args.mappings)
        if args.negative_control:
            verify_stripped_control(args.archive, args.mappings)
            print("Rejected deliberately stripped copy of candidate")
    except (OSError, ValueError, TypeError, AttributeError, zipfile.BadZipFile) as exc:
        print(f"{args.archive}: {exc}", file=sys.stderr)
        return 1
    print(f"Verified Forge production archive: {args.archive} SHA-256={digest}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
