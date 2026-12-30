list(APPEND CMAKE_MODULE_PATH "${CMAKE_SOURCE_DIR}/CMakeModules")

include(GenerateBuildInfo)
generate_build_info()

# The variable SRC_DIR must be passed into the script (since it uses the current build directory for all values of CMAKE_*_DIR)
set(VIDEO_CORE "${CMAKE_SOURCE_DIR}/src/video_core")
set(HASH_FILES
    "${VIDEO_CORE}/renderer_opengl/gl_shader_disk_cache.cpp"
    "${VIDEO_CORE}/renderer_opengl/gl_shader_disk_cache.h"
    "${VIDEO_CORE}/renderer_opengl/gl_shader_util.cpp"
    "${VIDEO_CORE}/renderer_opengl/gl_shader_util.h"
    "${VIDEO_CORE}/renderer_vulkan/vk_shader_util.cpp"
    "${VIDEO_CORE}/renderer_vulkan/vk_shader_util.h"
    "${VIDEO_CORE}/renderer_vulkan/vk_shader_disk_cache.cpp"
    "${VIDEO_CORE}/renderer_vulkan/vk_shader_disk_cache.h"
    "${VIDEO_CORE}/renderer_vulkan/vk_pipeline_cache.cpp"
    "${VIDEO_CORE}/renderer_vulkan/vk_pipeline_cache.h"
    "${VIDEO_CORE}/shader/generator/glsl_fs_shader_gen.cpp"
    "${VIDEO_CORE}/shader/generator/glsl_fs_shader_gen.h"
    "${VIDEO_CORE}/shader/generator/glsl_shader_decompiler.cpp"
    "${VIDEO_CORE}/shader/generator/glsl_shader_decompiler.h"
    "${VIDEO_CORE}/shader/generator/glsl_shader_gen.cpp"
    "${VIDEO_CORE}/shader/generator/glsl_shader_gen.h"
    "${VIDEO_CORE}/shader/generator/pica_fs_config.cpp"
    "${VIDEO_CORE}/shader/generator/pica_fs_config.h"
    "${VIDEO_CORE}/shader/generator/profile.h"
    "${VIDEO_CORE}/shader/generator/shader_gen.cpp"
    "${VIDEO_CORE}/shader/generator/shader_gen.h"
    "${VIDEO_CORE}/shader/generator/shader_uniforms.cpp"
    "${VIDEO_CORE}/shader/generator/shader_uniforms.h"
    "${VIDEO_CORE}/shader/generator/spv_fs_shader_gen.cpp"
    "${VIDEO_CORE}/shader/generator/spv_fs_shader_gen.h"
    "${VIDEO_CORE}/shader/shader.cpp"
    "${VIDEO_CORE}/shader/shader.h"
    "${VIDEO_CORE}/pica/regs_framebuffer.h"
    "${VIDEO_CORE}/pica/regs_lighting.h"
    "${VIDEO_CORE}/pica/regs_pipeline.h"
    "${VIDEO_CORE}/pica/regs_rasterizer.h"
    "${VIDEO_CORE}/pica/regs_shader.h"
    "${VIDEO_CORE}/pica/regs_texturing.h"
    "${VIDEO_CORE}/pica/regs_internal.cpp"
    "${VIDEO_CORE}/pica/regs_internal.h"
)
set(COMBINED "")
foreach (F IN LISTS HASH_FILES)
    file(READ ${F} TMP)
    set(COMBINED "${COMBINED}${TMP}")
endforeach()
# The free camera option changes the shaders, but not the sources, so hash as well.
if (ENABLE_FREECAM)
    set(COMBINED "${COMBINED}ENABLE_FREECAM")
endif()
string(MD5 SHADER_CACHE_VERSION "${COMBINED}")

# Our own commits since the last upstream merge keep the save state layout, so a suspended game
# survives an odin3 update. A merge may change a serialized class: it starts the list again.
set(SAVESTATE_REVS "")
execute_process(COMMAND git log -1 --merges --first-parent --format=%H
                WORKING_DIRECTORY "${CMAKE_SOURCE_DIR}"
                OUTPUT_VARIABLE LAST_MERGE OUTPUT_STRIP_TRAILING_WHITESPACE ERROR_QUIET)
# These merged upstream commits had their serialized classes compared and change none: the list goes on.
set(SAVESTATE_SAME_LAYOUT
    ab42e9699edc0702d3b78ade53f749f832c2243f
)
while (LAST_MERGE)
    execute_process(COMMAND git rev-parse --verify "${LAST_MERGE}^2"
                    WORKING_DIRECTORY "${CMAKE_SOURCE_DIR}"
                    OUTPUT_VARIABLE MERGED OUTPUT_STRIP_TRAILING_WHITESPACE ERROR_QUIET)
    execute_process(COMMAND git log -1 --merges --first-parent --format=%H "${LAST_MERGE}^1"
                    WORKING_DIRECTORY "${CMAKE_SOURCE_DIR}"
                    OUTPUT_VARIABLE PREVIOUS_MERGE OUTPUT_STRIP_TRAILING_WHITESPACE ERROR_QUIET)
    if (NOT MERGED IN_LIST SAVESTATE_SAME_LAYOUT OR NOT PREVIOUS_MERGE)
        break()
    endif()
    set(LAST_MERGE "${PREVIOUS_MERGE}")
endwhile()
if (LAST_MERGE)
    execute_process(COMMAND git rev-list --first-parent "${LAST_MERGE}^..HEAD"
                    WORKING_DIRECTORY "${CMAKE_SOURCE_DIR}"
                    OUTPUT_VARIABLE SAVESTATE_REVS OUTPUT_STRIP_TRAILING_WHITESPACE ERROR_QUIET)
    string(REPLACE "\n" " " SAVESTATE_REVS "${SAVESTATE_REVS}")
endif()
configure_file("${CMAKE_SOURCE_DIR}/src/common/scm_rev.cpp.in" "scm_rev.cpp" @ONLY)
