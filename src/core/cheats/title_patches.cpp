// Copyright 2026 Citra Emulator Project / Azahar Emulator Project
// Licensed under GPLv3 or any later version
// Refer to the LICENSE.txt file included.

#include "common/logging/log.h"
#include "common/settings.h"
#include "core/cheats/title_patches.h"
#include "core/core.h"
#include "core/hle/kernel/process.h"
#include "core/memory.h"

namespace Cheats {

namespace {

// Monster Hunter 4 Ultimate, EU without the update.
void PatchMonsterHunter4U(Core::System& system, const Kernel::Process& process) {
    constexpr VAddr SIGNATURE = 0x0014C6B8; // Literal holding RENDERER, moves with the update
    constexpr VAddr RENDERER = 0x010572C4;
    constexpr VAddr NOT_RENDERER = 0x010572CC; // Where the renderer is with the update
    constexpr u32 FLAGS_OFFSET = 0x6BA8;
    constexpr u32 FLAG_FSAA_2D = 1U << 10;
    constexpr u32 CHEAT_FLAGS = 0x010F036E;

    auto& memory = system.Memory();
    if (!memory.IsValidVirtualAddress(process, SIGNATURE) ||
        !memory.IsValidVirtualAddress(process, RENDERER) ||
        memory.Read32(process, SIGNATURE) != RENDERER) {
        return;
    }

    // The "No Dithering" cheat is made for the update: here it writes into another object, always
    // zero there, and the states keep it.
    const VAddr stray_addr = memory.Read32(process, NOT_RENDERER) + FLAGS_OFFSET;
    if (memory.IsValidVirtualAddress(process, stray_addr) &&
        memory.Read32(process, stray_addr) == CHEAT_FLAGS) {
        LOG_INFO(Core_Cheats, "Monster Hunter 4 Ultimate: stray cheat value cleared");
        memory.Write32(process, stray_addr, 0);
    }

    // The 2D antialiasing blends two shifted copies of the picture. Half a native pixel is
    // invisible on a console, and a blurry double image once the internal resolution goes up.
    if (Settings::values.resolution_factor.GetValue() == 1) {
        return;
    }
    const VAddr flags_addr = memory.Read32(process, RENDERER) + FLAGS_OFFSET;
    if (flags_addr == FLAGS_OFFSET || !memory.IsValidVirtualAddress(process, flags_addr)) {
        return;
    }
    const u32 flags = memory.Read32(process, flags_addr);
    if ((flags & FLAG_FSAA_2D) != 0) {
        LOG_INFO(Core_Cheats, "Monster Hunter 4 Ultimate: 2D FSAA off (flags {:08X})", flags);
        memory.Write32(process, flags_addr, flags & ~FLAG_FSAA_2D);
    }
}

} // Anonymous namespace

void ApplyTitlePatches(Core::System& system, const Kernel::Process& process) {
    if (process.codeset && process.codeset->program_id == 0x0004000000126100) {
        PatchMonsterHunter4U(system, process);
    }
}

} // namespace Cheats
