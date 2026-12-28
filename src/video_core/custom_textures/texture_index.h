// Copyright 2026 Citra Emulator Project / Azahar Emulator Project
// Licensed under GPLv2 or any later version
// Refer to the misc/licenses/gplv2.txt file included.

#pragma once

#include <chrono>
#include <condition_variable>
#include <mutex>
#include <optional>
#include <string>
#include <thread>
#include <vector>
#include "common/file_util.h"

namespace VideoCore {

/**
 * Lists the files of a texture pack. Walking a pack of thousands of folders on an SD card takes
 * half a minute, so the list is kept in a file: it is used as is at the next launches, and walked
 * again in the background for the launch after. A change at the root of the pack is seen at once.
 */
class TextureIndex {
public:
    explicit TextureIndex(std::string pack_path, std::string index_path);
    ~TextureIndex();

    /// Returns all the files of the pack, in the order FileUtil::ScanDirectoryTree finds them.
    std::vector<FileUtil::FSTEntry> List();

    /// Walks the pack in a thread once delay has passed, and saves the list if it has changed.
    void RefreshInBackground(std::chrono::milliseconds delay, std::chrono::milliseconds pause);

    /// Waits for the end of the background walk.
    void WaitForRefresh();

private:
    using Paths = std::vector<std::string>;

    std::optional<Paths> Load() const;
    void Save(const Paths& paths) const;
    std::string Header() const;

    /// Returns false if the walk has been stopped or a folder could not be read.
    bool Walk(const std::string& folder, Paths& paths, std::chrono::milliseconds pause);

    /// Returns false if the index is being destroyed.
    bool Sleep(std::chrono::milliseconds duration);

    std::string pack_path;
    std::string index_path;
    Paths known_paths;
    std::thread thread;
    std::mutex mutex;
    std::condition_variable stop_cv;
    bool stop{false};
};

} // namespace VideoCore
