// Copyright 2026 Citra Emulator Project / Azahar Emulator Project
// Licensed under GPLv2 or any later version
// Refer to the misc/licenses/gplv2.txt file included.

#ifndef _WIN32

#include <chrono>
#include <filesystem>
#include <fstream>
#include <string>
#include <vector>

#include <catch2/catch_test_macros.hpp>

#include "common/file_util.h"
#include "video_core/custom_textures/texture_index.h"

namespace {

using namespace std::chrono_literals;
namespace fs = std::filesystem;

struct Pack {
    Pack() {
        fs::remove_all(root);
        Add("Maps/Everwood/09/alpha/a.png");
        Add("Maps/Everwood/09/b.png");
        Add("UI/New folder/c - Copy.png");
        Add("d.png");
        fs::create_directories(root / "pack/Empty/Empty");
        path = (root / "pack/").string();
        index = (root / "cache/textures/pack.txt").string();
    }
    ~Pack() {
        fs::remove_all(root);
    }

    void Add(const std::string& name) {
        fs::create_directories((root / "pack" / name).parent_path());
        std::ofstream{root / "pack" / name} << name;
    }

    std::vector<std::string> Scan() const {
        FileUtil::FSTEntry entry;
        std::vector<FileUtil::FSTEntry> files;
        FileUtil::ScanDirectoryTree(path, entry, 64);
        FileUtil::GetAllFilesFromNestedEntries(entry, files);
        return Names(files);
    }

    std::vector<std::string> List() const {
        return Names(VideoCore::TextureIndex{path, index}.List());
    }

    static std::vector<std::string> Names(const std::vector<FileUtil::FSTEntry>& files) {
        std::vector<std::string> names;
        for (const auto& file : files) {
            REQUIRE(!file.isDirectory);
            REQUIRE(FileUtil::Exists(file.physicalName));
            names.push_back(fs::path{file.physicalName}.lexically_normal().string() + "|" +
                            file.virtualName);
        }
        return names;
    }

    fs::path root = fs::temp_directory_path() / "azahar_texture_index";
    std::string path;
    std::string index;
};

} // namespace

TEST_CASE("TextureIndex lists the files a scan finds, in the same order", "[video_core]") {
    const Pack pack;
    const auto expected = pack.Scan();
    REQUIRE(expected.size() == 4);
    REQUIRE(pack.List() == expected); // Walks the pack
    REQUIRE(FileUtil::Exists(pack.index));
    REQUIRE(pack.List() == expected); // Reads the index
}

TEST_CASE("TextureIndex sees a change in a deep folder after a refresh", "[video_core]") {
    Pack pack;
    const auto before = pack.List();
    pack.Add("Maps/Everwood/09/e.png");
    {
        VideoCore::TextureIndex index{pack.path, pack.index};
        REQUIRE(Pack::Names(index.List()) == before);
        index.RefreshInBackground(0ms, 0ms);
        index.WaitForRefresh();
    }
    REQUIRE(pack.List().size() == 5);
    REQUIRE(pack.List() == pack.Scan());
}

TEST_CASE("TextureIndex sees a change at the root of the pack at once", "[video_core]") {
    Pack pack;
    pack.List();
    pack.Add("Weapons/e.png");
    fs::last_write_time(pack.path, fs::file_time_type::clock::now() + 10s);
    REQUIRE(pack.List() == pack.Scan());
}

TEST_CASE("TextureIndex does not use a file cut short", "[video_core]") {
    const Pack pack;
    const auto expected = pack.List();
    fs::resize_file(pack.index, fs::file_size(pack.index) / 2);
    REQUIRE(pack.List() == expected);
}

TEST_CASE("TextureIndex stops its walk when it is destroyed", "[video_core]") {
    const Pack pack;
    const auto start = std::chrono::steady_clock::now();
    {
        VideoCore::TextureIndex index{pack.path, pack.index};
        index.List();
        index.RefreshInBackground(60s, 5ms);
    }
    REQUIRE(std::chrono::steady_clock::now() - start < 5s);
}

#endif
