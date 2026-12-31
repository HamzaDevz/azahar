// Copyright 2026 Citra Emulator Project / Azahar Emulator Project
// Licensed under GPLv3 or any later version
// Refer to the LICENSE.txt file included.

#include <catch2/catch_test_macros.hpp>
#include "common/threadsafe_queue.h"

namespace Common {

TEST_CASE("SPSCQueue: a long queue is freed without overflowing the stack", "[common]") {
    constexpr int count = 1'000'000;
    SPSCQueue<int> queue;
    for (int i = 0; i < count; i++) {
        queue.Push(i);
    }

    queue.Clear();
    REQUIRE(queue.Empty());

    queue.Push(7);
    int value{};
    REQUIRE(queue.Pop(value));
    REQUIRE(value == 7);
    REQUIRE_FALSE(queue.Pop(value));

    for (int i = 0; i < count; i++) {
        queue.Push(i);
    }
}

} // namespace Common
