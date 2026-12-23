cmake_minimum_required(VERSION 3.22.1)
project(node_bridge)

add_library(node_bridge SHARED node_bridge.cpp)

find_library(log-lib log)
target_link_libraries(node_bridge ${log-lib} dl)

# Android packages native executable assets when named lib*.so. The Gradle
# staging task copies this executable into generated jniLibs for packaging.
add_executable(node_runner node_project_runner.cpp)
set_target_properties(node_runner PROPERTIES OUTPUT_NAME "libnode_runner.so")
target_link_libraries(node_runner dl)
add_dependencies(node_bridge node_runner)
if (NODE_RUNNER_STAGE)
    add_custom_command(TARGET node_runner POST_BUILD
        COMMAND ${CMAKE_COMMAND} -E make_directory "${NODE_RUNNER_STAGE}/${ANDROID_ABI}"
        COMMAND ${CMAKE_COMMAND} -E copy_if_different "$<TARGET_FILE:node_runner>" "${NODE_RUNNER_STAGE}/${ANDROID_ABI}/libnode_runner.so"
        COMMENT "Staging the Node project executable for Android packaging")
endif()

add_library(node_project_bridge SHARED node_project_bridge.cpp)

string(REPLACE "," ";" KOREPLAY_OLLVM_ABI_LIST "${KOREPLAY_OLLVM_ABIS}")
if(KOREPLAY_OLLVM_ABI_LIST AND ANDROID_ABI IN_LIST KOREPLAY_OLLVM_ABI_LIST)
    # 这些 ABI 的 guard 由混淆工具链单独编译，其余 ABI 仍在这里编
    message(STATUS "mobile_guard for ${ANDROID_ABI} 交给混淆工具链：${KOREPLAY_OLLVM_ABI_LIST}")
else()
    # debug 构建无签名材料时不生成 guard_wb.h/guard_material.h，跳过防篡改库；
    # release 构建由 mobile-protection.gradle 传入 MOBILE_GUARD_MATERIAL_DIR 后照常编译。
    if(MOBILE_GUARD_MATERIAL_DIR AND EXISTS "${MOBILE_GUARD_MATERIAL_DIR}/guard_material.h")
        add_library(mobile_guard SHARED mobile_guard.cpp guard_cipher.cpp)
        target_compile_options(mobile_guard PRIVATE -fvisibility=hidden -fvisibility-inlines-hidden -O2
            -ffile-prefix-map==. -ffile-prefix-map==.)
        # 稳定的 build id 让同一份源码重编出同样的字节：guard 哈希变，已装插件就会失效
        target_link_options(mobile_guard PRIVATE -Wl,--build-id=none)
        target_include_directories(mobile_guard PRIVATE "${MOBILE_GUARD_MATERIAL_DIR}")
    else()
        message(STATUS "mobile_guard skipped for ${ANDROID_ABI}: no guard material (debug build)")
    endif()
endif()
