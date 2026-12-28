// Copyright 2026 Citra Emulator Project / Azahar Emulator Project
// Licensed under GPLv2 or any later version
// Refer to the misc/licenses/gplv2.txt file included.

#include <fmt/format.h>
#include "common/common_paths.h"
#include "common/logging/log.h"
#include "common/thread.h"
#include "video_core/custom_textures/texture_index.h"

#ifndef _WIN32
#include <dirent.h>
#include <sys/stat.h>
#endif
#if defined(ANDROID) && !defined(HAVE_LIBRETRO_VFS)
#include "common/android_utils.h"
#endif

namespace VideoCore {

namespace {

/// Returns the path the C library can open, or nothing if only FileUtil can read the folder.
std::optional<std::string> NativePath(const std::string& path) {
#ifdef _WIN32
    return std::nullopt;
#elif defined(ANDROID) && !defined(HAVE_LIBRETRO_VFS)
    if (!AndroidUtils::CanUseRawFS()) {
        return std::nullopt;
    }
    return AndroidUtils::TranslateFilePath(path);
#else
    return path;
#endif
}

} // namespace

TextureIndex::TextureIndex(std::string pack_path_, std::string index_path_)
    : pack_path{std::move(pack_path_)}, index_path{std::move(index_path_)} {}

TextureIndex::~TextureIndex() {
    {
        std::scoped_lock lock{mutex};
        stop = true;
    }
    stop_cv.notify_all();
    WaitForRefresh();
}

std::vector<FileUtil::FSTEntry> TextureIndex::List() {
    std::vector<FileUtil::FSTEntry> files;
    if (!NativePath(pack_path)) {
        FileUtil::FSTEntry root;
        FileUtil::ScanDirectoryTree(pack_path, root, 64);
        FileUtil::GetAllFilesFromNestedEntries(root, files);
        return files;
    }

    if (auto paths = Load()) {
        known_paths = std::move(*paths);
    } else {
        known_paths.clear();
        if (Walk("", known_paths, {})) {
            Save(known_paths);
        }
    }

    files.reserve(known_paths.size());
    for (const std::string& path : known_paths) {
        auto& file = files.emplace_back();
        file.isDirectory = false;
        file.size = 0;
        file.physicalName = pack_path + DIR_SEP + path;
        file.virtualName = path.substr(path.rfind(DIR_SEP_CHR) + 1);
    }
    return files;
}

void TextureIndex::RefreshInBackground(std::chrono::milliseconds delay,
                                       std::chrono::milliseconds pause) {
    if (thread.joinable() || !NativePath(pack_path)) {
        return;
    }
    thread = std::thread([this, delay, pause] {
        Common::SetCurrentThreadName("TextureIndex");
        Common::SetCurrentThreadPriority(Common::ThreadPriority::Low);
        Paths paths;
        if (!Sleep(delay) || !Walk("", paths, pause) || paths == known_paths) {
            return;
        }
        LOG_INFO(Render, "The texture pack has changed, {} files for the next launch",
                 paths.size());
        Save(paths);
    });
}

void TextureIndex::WaitForRefresh() {
    if (thread.joinable()) {
        thread.join();
    }
}

std::string TextureIndex::Header() const {
    s64 modified = 0;
#ifndef _WIN32
    struct stat info;
    if (const auto path = NativePath(pack_path); path && stat(path->c_str(), &info) == 0) {
        modified = static_cast<s64>(info.st_mtime);
    }
#endif
    return fmt::format("texture index 1 {}", modified);
}

std::optional<TextureIndex::Paths> TextureIndex::Load() const {
    if (!FileUtil::Exists(index_path)) {
        return std::nullopt;
    }
    std::string text;
    FileUtil::ReadFileToString(true, index_path, text);

    Paths lines;
    std::size_t begin = 0;
    for (std::size_t end; (end = text.find('\n', begin)) != std::string::npos; begin = end + 1) {
        lines.push_back(text.substr(begin, end - begin));
    }
    // The last line repeats the header, a file cut short is not used.
    if (lines.size() < 2 || lines.front() != Header() || lines.back() != lines.front()) {
        return std::nullopt;
    }
    lines.pop_back();
    lines.erase(lines.begin());
    return lines;
}

void TextureIndex::Save(const Paths& paths) const {
    const std::string header = Header();
    std::string text = header + '\n';
    for (const std::string& path : paths) {
        if (path.find('\n') != std::string::npos) {
            FileUtil::Delete(index_path);
            return;
        }
        text += path + '\n';
    }
    text += header + '\n';
    FileUtil::CreateFullPath(index_path);
    if (FileUtil::WriteStringToFile(true, index_path, text) != text.size()) {
        LOG_ERROR(Render, "Unable to write {}", index_path);
        FileUtil::Delete(index_path);
    }
}

bool TextureIndex::Walk(const std::string& folder, Paths& paths, std::chrono::milliseconds pause) {
#ifdef _WIN32
    return false;
#else
    if (!Sleep(pause)) {
        return false;
    }
    const std::string native_path = *NativePath(pack_path + DIR_SEP + folder);
    DIR* const dir = opendir(native_path.c_str());
    if (!dir) {
        LOG_ERROR(Render, "Unable to read the folder {}", native_path);
        return false;
    }
    std::vector<std::pair<std::string, bool>> entries;
    while (const dirent* entry = readdir(dir)) {
        const std::string name = entry->d_name;
        if (name == "." || name == "..") {
            continue;
        }
        bool is_directory = entry->d_type == DT_DIR;
        if (entry->d_type != DT_DIR && entry->d_type != DT_REG) {
            struct stat info;
            is_directory = stat((native_path + DIR_SEP + name).c_str(), &info) == 0 &&
                           S_ISDIR(info.st_mode);
        }
        entries.emplace_back(name, is_directory);
    }
    closedir(dir);

    for (const auto& [name, is_directory] : entries) {
        if (!is_directory) {
            paths.push_back(folder + name);
        } else if (!Walk(folder + name + DIR_SEP, paths, pause)) {
            return false;
        }
    }
    return true;
#endif
}

bool TextureIndex::Sleep(std::chrono::milliseconds duration) {
    std::unique_lock lock{mutex};
    if (duration.count() > 0) {
        stop_cv.wait_for(lock, duration, [this] { return stop; });
    }
    return !stop;
}

} // namespace VideoCore
