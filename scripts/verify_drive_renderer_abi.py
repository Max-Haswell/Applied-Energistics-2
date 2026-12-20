#!/usr/bin/env python3
"""Check bundled AE2 caller/callee ABI links in client and server release JARs."""

import argparse
import struct
from zipfile import ZipFile

TILE_CLASS = "appeng/tile/storage/TileDrive.class"
RENDERER_CLASS = "appeng/client/render/blocks/RenderDrive.class"
TILE_OWNER = "appeng/tile/storage/TileDrive"
BASE_CONTAINER_CLASS = "appeng/container/AEBaseContainer.class"
BASE_CONTAINER_OWNER = "appeng/container/AEBaseContainer"
DRIVE_CONTAINER_CLASS = "appeng/container/implementations/ContainerDrive.class"
DRIVE_CONTAINER_OWNER = "appeng/container/implementations/ContainerDrive"
DRIVE_WATCHER_CLASS = "appeng/tile/storage/TileDrive$DriveWatcher.class"
SYNC_REGISTRAR_DESCRIPTOR = "()Lappeng/container/sync/SyncRegistrar;"
CONFIG_MANAGER_DESCRIPTOR = "()Lappeng/api/util/IConfigManager;"
RESHUFFLE_ACCESS_DESCRIPTOR = "()Lappeng/api/config/AccessRestriction;"
IS_VALID_SRC_SLOT_DESCRIPTOR = "(Lappeng/container/slot/AppEngSlot;)Z"
VALID_DESTINATION_SLOTS_DESCRIPTOR = "(ZLnet/minecraft/item/ItemStack;)Ljava/util/List;"
VALID_DESTINATION_FAKE_SLOT_DESCRIPTOR = "(Lnet/minecraft/item/ItemStack;)Lappeng/container/slot/SlotFake;"
PRIMARY_GUI_DESCRIPTOR = "()Lappeng/container/PrimaryGui;"
SET_PRIMARY_GUI_DESCRIPTOR = "(Lappeng/container/PrimaryGui;)V"
TARGET_SLOT_INDEX_DESCRIPTOR = "()I"
SWITCHABLE_GUI_NEXT_DESCRIPTOR = "()I"
SET_SWITCHABLE_GUI_NEXT_DESCRIPTOR = "(I)V"
SYNC_MANAGER_DESCRIPTOR = "()Lappeng/container/sync/SyncManager;"
RECEIVE_SYNC_DESCRIPTOR = "(Lappeng/container/sync/SyncEndpoint;Lio/netty/buffer/ByteBuf;)V"
SYNC_MANAGER_OWNER = "appeng/container/sync/SyncManager"
GUI_CLASS = "appeng/client/gui/AEBaseGui.class"
CONTAINER_SYNC_PACKET_CLASS = "appeng/core/sync/packets/PacketContainerSync.class"
PART_PLACEMENT_CLASS = "appeng/parts/PartPlacement.class"
PART_PLACEMENT_OWNER = "appeng/parts/PartPlacement"
ITEM_MULTIPART_CLASS = "appeng/items/parts/ItemMultiPart.class"
ITEM_MULTIPART_OWNER = "appeng/items/parts/ItemMultiPart"
ITEM_FACADE_CLASS = "appeng/items/parts/ItemFacade.class"
ITEM_FACADE_OWNER = "appeng/items/parts/ItemFacade"
PLACE_ITEM_PART_DESCRIPTOR = (
    "(Lnet/minecraft/item/ItemStack;Lnet/minecraft/entity/player/EntityPlayer;"
    "Lnet/minecraft/world/World;IIILnet/minecraftforge/common/util/ForgeDirection;)Z"
)
WORLD_UNLOAD_HANDLER_CLASS = "com/gamerforea/ae/ModUtils$WorldUnloadHandler.class"
WORLD_UNLOAD_HANDLER_DESCRIPTOR = "(Lnet/minecraftforge/event/world/WorldEvent$Unload;)V"
APPENG_CLASS = "appeng/core/AppEng.class"
API_STORAGE_CLASS = "appeng/core/api/ApiStorage.class"
ITEM_LIST_CLASS = "appeng/util/item/ItemList.class"
ITEM_LIST_OWNER = "appeng/util/item/ItemList"
ITEM_LIST_CONSTRUCTORS = ("()V", "(Z)V")
RUSSIAN_LANG_RESOURCE = "assets/appliedenergistics2/lang/ru_RU.lang"
STACK_TYPE_REGISTRY_OWNER = "appeng/api/storage/data/AEStackTypeRegistry"
PRIMARY_GUI_API_REFERENCES = (
    ("appeng/container/ContainerSubGui.class", "setPrimaryGui", SET_PRIMARY_GUI_DESCRIPTOR),
    (
        "appeng/container/implementations/ContainerAdvancedLevelEmitter.class",
        "setPrimaryGui",
        SET_PRIMARY_GUI_DESCRIPTOR,
    ),
    ("appeng/core/sync/packets/PacketInventoryAction.class", "createPrimaryGui", PRIMARY_GUI_DESCRIPTOR),
    (
        "appeng/core/sync/packets/PacketInventoryAction.class",
        "getTargetSlotIndex",
        TARGET_SLOT_INDEX_DESCRIPTOR,
    ),
    ("appeng/core/sync/packets/PacketPatternValueSet.class", "getPrimaryGui", PRIMARY_GUI_DESCRIPTOR),
    ("appeng/core/sync/packets/PacketRemoteRename.class", "createPrimaryGui", PRIMARY_GUI_DESCRIPTOR),
    (
        "appeng/core/sync/packets/PacketRemoteRename.class",
        "getTargetSlotIndex",
        TARGET_SLOT_INDEX_DESCRIPTOR,
    ),
    ("appeng/core/sync/packets/PacketSwitchGuis.class", "createPrimaryGui", PRIMARY_GUI_DESCRIPTOR),
    ("appeng/core/sync/packets/PacketSwitchGuis.class", "getPrimaryGui", PRIMARY_GUI_DESCRIPTOR),
    (
        "appeng/core/sync/packets/PacketSwitchGuis.class",
        "getTargetSlotIndex",
        TARGET_SLOT_INDEX_DESCRIPTOR,
    ),
    (
        "appeng/container/implementations/ContainerInterfaceTerminal.class",
        "isValidSrcSlotForTransfer",
        IS_VALID_SRC_SLOT_DESCRIPTOR,
    ),
    (
        "appeng/container/implementations/ContainerInterfaceTerminal.class",
        "getValidDestinationSlots",
        VALID_DESTINATION_SLOTS_DESCRIPTOR,
    ),
)
REQUIRED_METHODS = {
    ("getColor", "()Lappeng/api/util/AEColor;"),
}


def read_u2(data, offset):
    return struct.unpack_from(">H", data, offset)[0]


def read_u4(data, offset):
    return struct.unpack_from(">I", data, offset)[0]


def skip_attributes(data, offset, count):
    for _ in range(count):
        attribute_length = read_u4(data, offset + 2)
        offset += 6 + attribute_length
    return offset


def parse_class(data):
    if data[:4] != b"\xca\xfe\xba\xbe":
        raise ValueError("not a Java class file")

    constant_pool_count = read_u2(data, 8)
    constant_pool = [None] * constant_pool_count
    offset = 10
    index = 1
    while index < constant_pool_count:
        tag = data[offset]
        offset += 1
        if tag == 1:  # CONSTANT_Utf8
            length = read_u2(data, offset)
            offset += 2
            constant_pool[index] = (tag, data[offset : offset + length].decode("utf-8", errors="replace"))
            offset += length
        elif tag in (3, 4):  # Integer, Float
            offset += 4
        elif tag in (5, 6):  # Long, Double (take two constant-pool slots)
            offset += 8
            index += 1
        elif tag in (7, 8, 16, 19, 20):  # Class, String, MethodType, Module, Package
            constant_pool[index] = (tag, read_u2(data, offset))
            offset += 2
        elif tag in (9, 10, 11, 12, 17, 18):  # refs, NameAndType, Dynamic, InvokeDynamic
            constant_pool[index] = (tag, read_u2(data, offset), read_u2(data, offset + 2))
            offset += 4
        elif tag == 15:  # MethodHandle
            constant_pool[index] = (tag, data[offset], read_u2(data, offset + 1))
            offset += 3
        else:
            raise ValueError(f"unknown constant-pool tag {tag}")
        index += 1

    def utf8(constant_index):
        entry = constant_pool[constant_index]
        if entry is None or entry[0] != 1:
            raise ValueError(f"constant-pool entry {constant_index} is not UTF-8")
        return entry[1]

    def class_name(constant_index):
        entry = constant_pool[constant_index]
        if entry is None or entry[0] != 7:
            raise ValueError(f"constant-pool entry {constant_index} is not a class")
        return utf8(entry[1])

    class_access_flags = read_u2(data, offset)
    offset += 2
    offset += 2  # this class
    superclass_index = read_u2(data, offset)
    superclass_name = class_name(superclass_index) if superclass_index else None
    offset += 2
    interface_count = read_u2(data, offset)
    offset += 2 + interface_count * 2

    field_count = read_u2(data, offset)
    offset += 2
    for _ in range(field_count):
        offset += 6  # access flags, name, descriptor
        attribute_count = read_u2(data, offset)
        offset = skip_attributes(data, offset + 2, attribute_count)

    methods = set()
    method_count = read_u2(data, offset)
    offset += 2
    for _ in range(method_count):
        access_flags = read_u2(data, offset)
        name = utf8(read_u2(data, offset + 2))
        descriptor = utf8(read_u2(data, offset + 4))
        methods.add((name, descriptor, access_flags))
        attribute_count = read_u2(data, offset + 6)
        offset = skip_attributes(data, offset + 8, attribute_count)

    method_references = set()
    for entry in constant_pool:
        if entry is None or entry[0] not in (10, 11):
            continue
        owner = class_name(entry[1])
        name_and_type = constant_pool[entry[2]]
        if name_and_type is None or name_and_type[0] != 12:
            raise ValueError("method reference has an invalid NameAndType entry")
        method_references.add((owner, utf8(name_and_type[1]), utf8(name_and_type[2])))

    return methods, method_references, superclass_name, class_access_flags


def verify_jar(path):
    with ZipFile(path) as jar:
        tile_methods, _, _, _ = parse_class(jar.read(TILE_CLASS))
        _, renderer_references, _, _ = parse_class(jar.read(RENDERER_CLASS))
        base_container_methods, base_container_references, _, _ = parse_class(jar.read(BASE_CONTAINER_CLASS))
        _, drive_container_references, drive_container_superclass, _ = parse_class(jar.read(DRIVE_CONTAINER_CLASS))
        _, drive_watcher_references, _, _ = parse_class(jar.read(DRIVE_WATCHER_CLASS))
        _, gui_references, _, _ = parse_class(jar.read(GUI_CLASS))
        _, packet_references, _, _ = parse_class(jar.read(CONTAINER_SYNC_PACKET_CLASS))
        primary_gui_api_references = {}
        for caller, _, _ in PRIMARY_GUI_API_REFERENCES:
            if caller not in primary_gui_api_references:
                _, references, _, _ = parse_class(jar.read(caller))
                primary_gui_api_references[caller] = references
        part_placement_methods, _, _, _ = parse_class(jar.read(PART_PLACEMENT_CLASS))
        _, item_multipart_references, _, _ = parse_class(jar.read(ITEM_MULTIPART_CLASS))
        _, item_facade_references, _, _ = parse_class(jar.read(ITEM_FACADE_CLASS))
        unload_methods, _, _, unload_class_access = parse_class(jar.read(WORLD_UNLOAD_HANDLER_CLASS))
        _, appeng_references, _, _ = parse_class(jar.read(APPENG_CLASS))
        item_list_methods, _, _, _ = parse_class(jar.read(ITEM_LIST_CLASS))
        _, api_storage_references, _, _ = parse_class(jar.read(API_STORAGE_CLASS))
        for required_class in (
            "appeng/container/sync/SyncManager.class",
            "appeng/container/sync/SyncEndpoint.class",
            "appeng/api/storage/data/AEStackTypeRegistry.class",
            "appeng/integration/modules/NEIHelpers/NEICellSearchFilter.class",
        ):
            if required_class not in jar.namelist():
                raise SystemExit(f"{path}: missing required runtime class {required_class}")
        if RUSSIAN_LANG_RESOURCE not in jar.namelist():
            raise SystemExit(f"{path}: missing bundled Russian AppEng.cfg descriptions")

    for constructor_descriptor in ITEM_LIST_CONSTRUCTORS:
        if not any(
            method_name == "<init>"
            and method_descriptor == constructor_descriptor
            and access_flags & 0x0001
            for method_name, method_descriptor, access_flags in item_list_methods
        ):
            raise SystemExit(f"{path}: ItemList is missing public constructor {constructor_descriptor}")
        if (ITEM_LIST_OWNER, "<init>", constructor_descriptor) not in api_storage_references:
            raise SystemExit(f"{path}: ApiStorage is missing its ItemList.<init>{constructor_descriptor} reference")

    if (STACK_TYPE_REGISTRY_OWNER, "initNetworkIds", "()V") not in appeng_references:
        raise SystemExit(f"{path}: AppEng does not initialize AE stack-type network IDs")

    for name, descriptor in REQUIRED_METHODS:
        if not any(
            method_name == name and method_descriptor == descriptor and access_flags & 0x0001
            for method_name, method_descriptor, access_flags in tile_methods
        ):
            raise SystemExit(f"{path}: TileDrive does not declare public {name}{descriptor}")
        if (TILE_OWNER, name, descriptor) not in renderer_references:
            raise SystemExit(f"{path}: RenderDrive does not reference TileDrive.{name}{descriptor}")

    config_manager_accessor = next(
        (
            access_flags
            for method_name, method_descriptor, access_flags in tile_methods
            if method_name == "getConfigManager" and method_descriptor == CONFIG_MANAGER_DESCRIPTOR
        ),
        None,
    )
    if (
        config_manager_accessor is None
        or not config_manager_accessor & 0x0001
        or config_manager_accessor & 0x0008
    ):
        raise SystemExit(
            f"{path}: TileDrive must declare public instance getConfigManager{CONFIG_MANAGER_DESCRIPTOR}"
        )
    if (TILE_OWNER, "getConfigManager", CONFIG_MANAGER_DESCRIPTOR) not in drive_container_references:
        raise SystemExit(
            f"{path}: ContainerDrive is missing its TileDrive.getConfigManager{CONFIG_MANAGER_DESCRIPTOR} reference"
        )

    reshuffle_access_accessor = next(
        (
            access_flags
            for method_name, method_descriptor, access_flags in tile_methods
            if method_name == "getReshuffleAccess" and method_descriptor == RESHUFFLE_ACCESS_DESCRIPTOR
        ),
        None,
    )
    if (
        reshuffle_access_accessor is None
        or not reshuffle_access_accessor & 0x0001
        or reshuffle_access_accessor & 0x0008
    ):
        raise SystemExit(
            f"{path}: TileDrive must declare public instance getReshuffleAccess{RESHUFFLE_ACCESS_DESCRIPTOR}"
        )
    if (TILE_OWNER, "getReshuffleAccess", RESHUFFLE_ACCESS_DESCRIPTOR) not in drive_watcher_references:
        raise SystemExit(
            f"{path}: bundled TileDrive.DriveWatcher is missing its getReshuffleAccess{RESHUFFLE_ACCESS_DESCRIPTOR} reference"
        )

    sync_registrar = next(
        (
            access_flags
            for method_name, method_descriptor, access_flags in base_container_methods
            if method_name == "syncRegistrar" and method_descriptor == SYNC_REGISTRAR_DESCRIPTOR
        ),
        None,
    )
    if sync_registrar is None or not sync_registrar & 0x0004 or not sync_registrar & 0x0010 or sync_registrar & 0x0008:
        raise SystemExit(
            f"{path}: AEBaseContainer must declare protected final instance syncRegistrar{SYNC_REGISTRAR_DESCRIPTOR}"
        )
    public_sync_apis = (
        ("getSyncManager", SYNC_MANAGER_DESCRIPTOR),
        ("receiveSyncData", RECEIVE_SYNC_DESCRIPTOR),
    )
    for name, descriptor in public_sync_apis:
        access_flags = next(
            (
                flags
                for method_name, method_descriptor, flags in base_container_methods
                if method_name == name and method_descriptor == descriptor
            ),
            None,
        )
        if access_flags is None or not access_flags & 0x0001 or access_flags & 0x0008:
            raise SystemExit(f"{path}: AEBaseContainer must declare public instance {name}{descriptor}")

    gui_transfer_apis = (
        ("isValidSrcSlotForTransfer", IS_VALID_SRC_SLOT_DESCRIPTOR),
        ("getValidDestinationSlots", VALID_DESTINATION_SLOTS_DESCRIPTOR),
        ("getValidDestinationFakeSlot", VALID_DESTINATION_FAKE_SLOT_DESCRIPTOR),
    )
    for name, descriptor in gui_transfer_apis:
        access_flags = next(
            (
                flags
                for method_name, method_descriptor, flags in base_container_methods
                if method_name == name and method_descriptor == descriptor
            ),
            None,
        )
        if access_flags is None or not access_flags & 0x0001 or access_flags & 0x0008:
            raise SystemExit(f"{path}: AEBaseContainer must declare public instance {name}{descriptor}")
        if (BASE_CONTAINER_OWNER, name, descriptor) not in gui_references:
            raise SystemExit(f"{path}: AEBaseGui is missing its AEBaseContainer.{name}{descriptor} reference")

    primary_gui_apis = (
        ("setPrimaryGui", SET_PRIMARY_GUI_DESCRIPTOR),
        ("createPrimaryGui", PRIMARY_GUI_DESCRIPTOR),
        ("getPrimaryGui", PRIMARY_GUI_DESCRIPTOR),
        ("getTargetSlotIndex", TARGET_SLOT_INDEX_DESCRIPTOR),
        ("getSwitchAbleGuiNext", SWITCHABLE_GUI_NEXT_DESCRIPTOR),
        ("setSwitchAbleGuiNext", SET_SWITCHABLE_GUI_NEXT_DESCRIPTOR),
    )
    for name, descriptor in primary_gui_apis:
        access_flags = next(
            (
                flags
                for method_name, method_descriptor, flags in base_container_methods
                if method_name == name and method_descriptor == descriptor
            ),
            None,
        )
        if access_flags is None or not access_flags & 0x0001 or access_flags & 0x0008:
            raise SystemExit(f"{path}: AEBaseContainer must declare public instance {name}{descriptor}")
    for caller, name, descriptor in PRIMARY_GUI_API_REFERENCES:
        references = primary_gui_api_references[caller]
        if (BASE_CONTAINER_OWNER, name, descriptor) not in references:
            raise SystemExit(f"{path}: {caller} is missing its AEBaseContainer.{name}{descriptor} reference")

    if (SYNC_MANAGER_OWNER, "flushSync", "()V") not in base_container_references:
        raise SystemExit(f"{path}: AEBaseContainer.detectAndSendChanges does not flush container sync updates")
    if (BASE_CONTAINER_OWNER, "getSyncManager", SYNC_MANAGER_DESCRIPTOR) not in gui_references:
        raise SystemExit(f"{path}: AEBaseGui does not resolve AEBaseContainer.getSyncManager")
    if (BASE_CONTAINER_OWNER, "receiveSyncData", RECEIVE_SYNC_DESCRIPTOR) not in packet_references:
        raise SystemExit(f"{path}: PacketContainerSync is missing its typed receiveSyncData reference")

    place_item_part = next(
        (
            flags
            for method_name, method_descriptor, flags in part_placement_methods
            if method_name == "placeItemPart" and method_descriptor == PLACE_ITEM_PART_DESCRIPTOR
        ),
        None,
    )
    if place_item_part is None or not place_item_part & 0x0001 or not place_item_part & 0x0008:
        raise SystemExit(f"{path}: PartPlacement must declare public static placeItemPart{PLACE_ITEM_PART_DESCRIPTOR}")
    for caller, references in (
        (ITEM_MULTIPART_OWNER, item_multipart_references),
        (ITEM_FACADE_OWNER, item_facade_references),
    ):
        if (PART_PLACEMENT_OWNER, "placeItemPart", PLACE_ITEM_PART_DESCRIPTOR) not in references:
            raise SystemExit(f"{path}: {caller} is missing its PartPlacement.placeItemPart reference")

    if not unload_class_access & 0x0001:
        raise SystemExit(f"{path}: ModUtils.WorldUnloadHandler must be public for Forge's generated event invoker")
    unload_handler = next(
        (
            flags
            for method_name, method_descriptor, flags in unload_methods
            if method_name == "onWorldUnload" and method_descriptor == WORLD_UNLOAD_HANDLER_DESCRIPTOR
        ),
        None,
    )
    if unload_handler is None or not unload_handler & 0x0001:
        raise SystemExit(f"{path}: ModUtils.WorldUnloadHandler.onWorldUnload must be public")

    if drive_container_superclass != BASE_CONTAINER_OWNER:
        raise SystemExit(
            f"{path}: ContainerDrive extends {drive_container_superclass}, expected {BASE_CONTAINER_OWNER}"
        )
    if (DRIVE_CONTAINER_OWNER, "syncRegistrar", SYNC_REGISTRAR_DESCRIPTOR) not in drive_container_references:
        raise SystemExit(f"{path}: ContainerDrive is missing its syncRegistrar method reference")

    print(
        f"{path}: drive renderer/configuration, GUI transfer/switch APIs, part-placement, "
        "container-sync ABI, ItemList constructor ABI, NEI cell-search provider, "
        "stack-type network initialization, Russian config localization, and world-unload access are compatible"
    )


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("jars", nargs="+", help="release JARs to inspect")
    args = parser.parse_args()

    for jar_path in args.jars:
        try:
            verify_jar(jar_path)
        except SystemExit as error:
            print(f"::error title=Packaged AE2 ABI::{error}", flush=True)
            raise
        except Exception as error:
            detail = f"{jar_path}: {type(error).__name__}: {error}"
            print(f"::error title=Packaged AE2 ABI::{detail}", flush=True)
            raise SystemExit(1) from error


if __name__ == "__main__":
    main()
