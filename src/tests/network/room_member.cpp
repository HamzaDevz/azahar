// Copyright Citra Emulator Project / Azahar Emulator Project
// Licensed under GPLv2 or any later version
// Refer to the license.txt file included.

#include <catch2/catch_test_macros.hpp>
#include "network/room_member.h"

TEST_CASE("RoomMember: leaving when no room was joined does nothing", "[network]") {
    Network::RoomMember member;
    member.Leave();
    REQUIRE(member.GetState() == Network::RoomMember::State::Idle);
    member.Leave();
    REQUIRE_FALSE(member.IsConnected());
}
