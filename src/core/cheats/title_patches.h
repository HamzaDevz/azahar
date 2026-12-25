// Copyright 2026 Citra Emulator Project / Azahar Emulator Project
// Licensed under GPLv3 or any later version
// Refer to the LICENSE.txt file included.

#pragma once

namespace Core {
class System;
}

namespace Kernel {
class Process;
}

namespace Cheats {

/// Applies the display fixes a title needs above the native resolution. They are not user cheats
void ApplyTitlePatches(Core::System& system, const Kernel::Process& process);

} // namespace Cheats
