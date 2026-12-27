# - Find poppler-cpp
#
# Once done this will define:
#   PopplerCpp_FOUND
#   PopplerCpp_INCLUDE_DIRS
#   PopplerCpp_LIBRARIES
#   POPPLER_CPP_VERSION

find_path(POPPLER_CPP_INCLUDE_DIR
          NAMES poppler/cpp/poppler-document.h)

find_library(POPPLER_CPP_LIBRARY
             NAMES poppler-cpp)

find_library(POPPLER_CORE_LIBRARY
             NAMES poppler)

set(POPPLER_CPP_VERSION "")
if (POPPLER_CPP_INCLUDE_DIR)
    file(STRINGS "${POPPLER_CPP_INCLUDE_DIR}/poppler/cpp/poppler-version.h" _poppler_ver_line
         REGEX "^#define POPPLER_VERSION[ \t]+\"[0-9.]+\"")
    if (_poppler_ver_line)
        string(REGEX REPLACE "^#define POPPLER_VERSION[ \t]+\"([0-9.]+)\".*" "\\1" POPPLER_CPP_VERSION "${_poppler_ver_line}")
    endif()
endif()

include(FindPackageHandleStandardArgs)
find_package_handle_standard_args(PopplerCpp
                                  REQUIRED_VARS POPPLER_CPP_LIBRARY POPPLER_CORE_LIBRARY POPPLER_CPP_INCLUDE_DIR
                                  VERSION_VAR POPPLER_CPP_VERSION)

if (PopplerCpp_FOUND)
    set(PopplerCpp_INCLUDE_DIRS ${POPPLER_CPP_INCLUDE_DIR})
    set(PopplerCpp_LIBRARIES ${POPPLER_CPP_LIBRARY} ${POPPLER_CORE_LIBRARY})
endif()

mark_as_advanced(POPPLER_CPP_INCLUDE_DIR POPPLER_CPP_LIBRARY POPPLER_CORE_LIBRARY POPPLER_CPP_VERSION)
