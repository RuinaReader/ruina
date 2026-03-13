# For more information about using CMake with Android Studio, read the
# documentation: https://d.android.com/studio/projects/add-native-code.html

cmake_minimum_required(VERSION 3.18.1)

project("crengine_ng_jni")

set(CMAKE_C_FLAGS_DEBUG     "${CMAKE_C_FLAGS_DEBUG}     -D_DEBUG=1 -DDEBUG=1")
set(CMAKE_CXX_FLAGS_DEBUG   "${CMAKE_CXX_FLAGS_DEBUG}   -D_DEBUG=1 -DDEBUG=1")
set(CMAKE_C_FLAGS_RELEASE   "${CMAKE_C_FLAGS_RELEASE}   -DNDEBUG=1 -O2")
set(CMAKE_CXX_FLAGS_RELEASE "${CMAKE_CXX_FLAGS_RELEASE} -DNDEBUG=1 -O2")

# Set crengine-ng path
if (NOT CRENGINE_NG_COMMON_PREFIX_PATH)
    message(FATAL_ERROR "CRENGINE_NG_COMMON_PREFIX_PATH not defined!")
endif (NOT CRENGINE_NG_COMMON_PREFIX_PATH)

if ("${CMAKE_ANDROID_ARCH_ABI}" STREQUAL "arm64-v8a")
    set(CRENGINE_NG_ARCH_PREFIX_PATH "${CRENGINE_NG_COMMON_PREFIX_PATH}/arm64-v8a")
elseif ("${CMAKE_ANDROID_ARCH_ABI}" STREQUAL "armeabi-v7a")
    set(CRENGINE_NG_ARCH_PREFIX_PATH "${CRENGINE_NG_COMMON_PREFIX_PATH}/armeabi-v7a")
elseif ("${CMAKE_ANDROID_ARCH_ABI}" STREQUAL "x86")
    set(CRENGINE_NG_ARCH_PREFIX_PATH "${CRENGINE_NG_COMMON_PREFIX_PATH}/x86")
elseif ("${CMAKE_ANDROID_ARCH_ABI}" STREQUAL "x86_64")
    set(CRENGINE_NG_ARCH_PREFIX_PATH "${CRENGINE_NG_COMMON_PREFIX_PATH}/x86_64")
else ()
    message(FATAL_ERROR "Unsupported ABI=${CMAKE_ANDROID_ARCH_ABI}")
endif ()
if (NOT EXISTS ${CRENGINE_NG_ARCH_PREFIX_PATH})
    message(FATAL_ERROR "${CRENGINE_NG_ARCH_PREFIX_PATH} not exist!")
endif ()
list(APPEND CMAKE_FIND_ROOT_PATH "${CRENGINE_NG_ARCH_PREFIX_PATH}")

get_filename_component(NATIVE_LIBS_DIR "${CRENGINE_NG_COMMON_PREFIX_PATH}/.." ABSOLUTE)
if ("${CMAKE_ANDROID_ARCH_ABI}" STREQUAL "arm64-v8a")
    set(THIRDPARTY_TRIPLET "aarch64-linux-android")
elseif ("${CMAKE_ANDROID_ARCH_ABI}" STREQUAL "armeabi-v7a")
    set(THIRDPARTY_TRIPLET "arm-linux-androideabi")
elseif ("${CMAKE_ANDROID_ARCH_ABI}" STREQUAL "x86")
    set(THIRDPARTY_TRIPLET "i686-linux-android")
elseif ("${CMAKE_ANDROID_ARCH_ABI}" STREQUAL "x86_64")
    set(THIRDPARTY_TRIPLET "x86_64-linux-android")
else ()
    message(FATAL_ERROR "Unsupported ABI=${CMAKE_ANDROID_ARCH_ABI}")
endif ()
set(THIRDPARTY_PREFIX "${NATIVE_LIBS_DIR}/prefix/${THIRDPARTY_TRIPLET}")
if (NOT EXISTS ${THIRDPARTY_PREFIX})
    message(FATAL_ERROR "${THIRDPARTY_PREFIX} not exist!")
endif ()

find_library(log-lib log)
find_library(android-lib android)
#set(CMAKE_FIND_DEBUG_MODE ON)
find_package(crengine-ng 0.9.13 REQUIRED CONFIG)

include_directories(${CRENGINE_NG_INCLUDE_DIR})
include_directories(${THIRDPARTY_PREFIX}/include)

set(CMAKE_CXX_FLAGS "${CMAKE_CXX_FLAGS} -fvisibility=hidden")
set(CMAKE_CXX_FLAGS_RELEASE "${CMAKE_CXX_FLAGS_RELEASE} -flto")
set(CMAKE_CXX_FLAGS_RELWITHDEBINFO "${CMAKE_CXX_FLAGS_RELWITHDEBINFO} -flto")

set(SRC_LIST
        crengine-ng-jni.cpp
        crengine-ng-binding.cpp
        crlog-jnibridge.cpp
        crjnienv.cpp
        lvtocitem-binding.cpp
        jnigraphicslib.cpp
        lvcolordrawbufex.cpp
        lvpdfview.cpp
        lvpdfview_wrapper_private.cpp
        lvdocview_wrapper.cpp
        lvdocview_wrapper_private.cpp
        lvdocviewcallback-jnibridge.cpp
        hyphdataloaderproxy.cpp
)

add_library(crengine_ng_jni SHARED ${SRC_LIST})

set(POPPLER_CORE_LIB "${THIRDPARTY_PREFIX}/lib/libpoppler.a")
if (NOT EXISTS ${POPPLER_CORE_LIB})
    message(FATAL_ERROR "${POPPLER_CORE_LIB} not exist!")
endif ()
set(ICONV_LIB "${THIRDPARTY_PREFIX}/lib/libiconv.a")
if (NOT EXISTS ${ICONV_LIB})
    message(FATAL_ERROR "${ICONV_LIB} not exist!")
endif ()
set(CHARSET_LIB "${THIRDPARTY_PREFIX}/lib/libcharset.a")
if (NOT EXISTS ${CHARSET_LIB})
    message(FATAL_ERROR "${CHARSET_LIB} not exist!")
endif ()

target_link_libraries(crengine_ng_jni
        ${log-lib}
        ${android-lib}
        crengine-ng::crengine-ng_static
    ${POPPLER_CORE_LIB}
        ${ICONV_LIB}
        ${CHARSET_LIB}
)
