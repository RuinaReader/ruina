cmake_minimum_required(VERSION 3.22)
project(script-host C)

set(CMAKE_C_STANDARD 11)
set(CMAKE_C_EXTENSIONS ON)
if(NOT CMAKE_BUILD_TYPE)
    set(CMAKE_BUILD_TYPE Release)
endif()
set(CMAKE_C_FLAGS_RELEASE "-O2 -DNDEBUG")
option(SCRIPT_HOST_TESTS "Build the programs of the tests as well, which must never be shipped" OFF)

include(CheckCCompilerFlag)
set(HARDENING -fstack-protector-strong -ffunction-sections -fdata-sections -fno-strict-aliasing)
foreach(flag -ftrivial-auto-var-init=zero -fstack-clash-protection -fcf-protection=full -mbranch-protection=standard)
    string(MAKE_C_IDENTIFIER "HAS${flag}" name)
    check_c_compiler_flag("${flag}" ${name})
    if(${name})
        list(APPEND HARDENING ${flag})
    endif()
endforeach()
set(WARNINGS -Wall -Wextra -Wshadow -Wconversion -Wstrict-prototypes -Wmissing-prototypes -Wvla)

set(SOURCES src/main.c src/engine.c src/message.c src/sandbox.c src/scripts.c src/utf8.c)
set(SOURCES_WITHOUT_SANDBOX ${SOURCES})
list(REMOVE_ITEM SOURCES_WITHOUT_SANDBOX src/sandbox.c)

file(GLOB SCRIPTS CONFIGURE_DEPENDS js/*.js vendor/xmldom/lib/*.js vendor/xpath/*.js)
set_source_files_properties(src/scripts.c PROPERTIES
    OBJECT_DEPENDS "${SCRIPTS}"
    COMPILE_DEFINITIONS "SOURCE_FOLDER=\"${CMAKE_CURRENT_SOURCE_DIR}\"")

add_library(engine OBJECT vendor/quickjs/quickjs-amalgam.c)
target_compile_definitions(engine PRIVATE _GNU_SOURCE)
# The code of others, unchanged. Its warnings are theirs.
target_compile_options(engine PRIVATE -w -fPIE ${HARDENING})

function(add_host name)
    add_executable(${name} ${ARGN} $<TARGET_OBJECTS:engine>)
    target_include_directories(${name} PRIVATE src)
    target_include_directories(${name} SYSTEM PRIVATE vendor/quickjs)
    target_compile_definitions(${name} PRIVATE _FORTIFY_SOURCE=2)
    target_compile_options(${name} PRIVATE -fPIE ${WARNINGS} ${HARDENING})
    # With the C library in it, so that each system runs exactly the kernel calls that the tests have seen
    target_link_options(${name} PRIVATE -static-pie -Wl,--gc-sections -Wl,-z,relro,-z,now,-z,noexecstack)
    target_link_libraries(${name} PRIVATE m)
endfunction()

add_host(script-host ${SOURCES})

if(SCRIPT_HOST_TESTS)
    # A build that has lost its sandbox: the app has to notice
    add_host(script-host-open ${SOURCES_WITHOUT_SANDBOX})
    target_compile_definitions(script-host-open PRIVATE TEST_WITHOUT_SANDBOX)
    # Its scripts can call the kernel, as after an attack on the engine that has worked
    add_host(script-host-broken ${SOURCES})
    target_compile_definitions(script-host-broken PRIVATE TEST_KERNEL_CALLS)
    # Starts a program where the kernel gives no filter
    add_executable(without-seccomp tests/without-seccomp.c)
    target_compile_options(without-seccomp PRIVATE ${WARNINGS})

    # These need more of the kernel than the sandbox leaves
    set(SANITIZERS -fsanitize=address,undefined -fno-sanitize-recover=all -fno-omit-frame-pointer -g1 -O1)
    add_executable(message-test tests/message-test.c src/message.c src/utf8.c)
    target_include_directories(message-test PRIVATE src)
    target_compile_options(message-test PRIVATE ${WARNINGS} ${SANITIZERS})
    target_link_options(message-test PRIVATE ${SANITIZERS})
    add_executable(script-host-sanitized ${SOURCES_WITHOUT_SANDBOX} vendor/quickjs/quickjs-amalgam.c)
    target_include_directories(script-host-sanitized PRIVATE src)
    target_include_directories(script-host-sanitized SYSTEM PRIVATE vendor/quickjs)
    target_compile_definitions(script-host-sanitized PRIVATE _GNU_SOURCE TEST_WITHOUT_SANDBOX)
    target_compile_options(script-host-sanitized PRIVATE ${SANITIZERS} -w)
    target_link_options(script-host-sanitized PRIVATE ${SANITIZERS})
    target_link_libraries(script-host-sanitized PRIVATE m)
endif()
