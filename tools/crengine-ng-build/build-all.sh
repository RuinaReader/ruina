#!/bin/bash

###########################################################################
#   LxReader, crengine-ng builder                                         #
#   Copyright (C) 2024,2025 Aleksey Chernov <valexlin@gmail.com>          #
#                                                                         #
#   This program is free software: you can redistribute it and/or modify  #
#   it under the terms of the GNU General Public License as published by  #
#   the Free Software Foundation, either version 3 of the License, or     #
#   (at your option) any later version.                                   #
#                                                                         #
#   This program is distributed in the hope that it will be useful,       #
#   but WITHOUT ANY WARRANTY; without even the implied warranty of        #
#   MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the         #
#   GNU General Public License for more details.                          #
#                                                                         #
#   You should have received a copy of the GNU General Public License     #
#   along with this program.  If not, see <https://www.gnu.org/licenses/>.#
###########################################################################

#  In make.conf the following variables must be defined:
# ANDROID_HOME
# ANDROID_NDK_ROOT
# ANDROID_NDK_HOST_TAG
# ANDROID_CMAKE
#  optional
# MAKE_OPTS

#set -x

VERSION="0.9.13"
SRCFILE="crengine-ng-${VERSION}.tar.bz2"
SRCDIR="crengine-ng-${VERSION}"
SRCURL="https://gitlab.com/syulze/crengine-ng/-/archive/${VERSION}/${SRCFILE}"
SHA512="5289d045dd226b34747c70ca109eeee1d54d69309213d15bd788db554f76a1eefe7eb47f02bb91ea4a96a418e07b6c3df199ed26ff40800e6cdfdb93862f6a15"


source ./make.conf

ANDROID_TOOLCHAIN_PATH_BIN="${ANDROID_NDK_ROOT}/toolchains/llvm/prebuilt/${ANDROID_NDK_HOST_TAG}/bin"

dump_log_tail()
{
	local log_file="$1"
	if [ -f "${log_file}" ]
	then
		echo "--- ${log_file} (last 200 lines) ---"
		tail -n 200 "${log_file}" || true
		echo "--- end ${log_file} ---"
	fi
}
ANDROID_TOOLS_PATH_BIN="${ANDROID_NDK_ROOT}/prebuilt/${ANDROID_NDK_HOST_TAG}/bin:${ANDROID_CMAKE}/bin"
export PATH="${ANDROID_TOOLCHAIN_PATH_BIN}:${ANDROID_TOOLS_PATH_BIN}:${PATH}"

tmpd="./tmp"
libs_prefix_base=`realpath ../../native-libs/prefix`
target_dir_base=`realpath ../../native-libs`
cre_source_dir=

die()
{
	echo $*
	exit 1
}

# lowercase $1
#buildtype=${1,,}
buildtype=`echo $1 | tr '[:upper:]' '[:lower:]'`
if [ "x${buildtype}" = "x" ]
then
	echo "You must specify build type, one of:"
	echo "  release"
	echo "  debug"
	echo "  relwithdebinfo"
	die "Terminated"
fi
shift
clean_mode=no
verbose_mode=no
while [ -n "$1" ]
do
	if [ "x$1" = "xclean" -o "x$1" = "x--clean" ]
	then
		clean_mode=yes
	elif [ "x$1" = "x--verbose" -o "x$1" = "x-V" ]
	then
		verbose_mode=yes
	fi
	shift
done

cmake_build_type=
prefix_prefix=
builddir_prefix=
case "${buildtype}" in
	release)
		cmake_build_type="Release"
		buildfir_prefix="release"
		prefix_prefix="${target_dir_base}/image"
		;;
	debug)
		cmake_build_type="Debug"
		buildfir_prefix="debug"
		prefix_prefix="${target_dir_base}/image-debug"
		;;
	relwithdebinfo|releasewithdebinfo)
		cmake_build_type="RelWithDebInfo"
		buildfir_prefix="relwithdebinfo"
		prefix_prefix="${target_dir_base}/image-relwithdebinfo"
		;;
	*)
		die "Invalid build type!"
esac

: "${ARCH_LIST:=arm64-v8a armeabi-v7a x86_64 x86}"
arch_list="${ARCH_LIST}"

arm64_thirdparty="aarch64-linux-android"
armeabi_v7a_thirdparty="arm-linux-androideabi"
x86_64_thirdparty="x86_64-linux-android"
x86_thirdparty="i686-linux-android"


warn()
{
	echo $*
}

_var_value_is_true()
{
	local ret=1
	case "${1}" in
	"yes"|"YES"|"y"|"Y")
		ret=0
		;;
	"true"|"TRUE"|"t"|"T")
		ret=0
		;;
	"on"|"ON")
		ret=0
		;;
	esac
	return $ret
}

do_fetch()
{
	pushd "${tmpd}"
	local exist=
	local valid=
	test -f "${SRCFILE}" && exist=y
	if [ "x${exist}" != "xy" ]
	then
		curl -f -L -O ${SRCURL} || warn "Failed to fetch sources!"
	fi
	test -f "${SRCFILE}" && exist=y
	if [ "x${exist}" = "xy" ]
	then
		# check sha512 summ
		echo "${SHA512} *${SRCFILE}" > "${SRCFILE}.sha512"
		shasum -c "${SRCFILE}.sha512" && valid=y
		rm -f "${tmpd}/${SRCFILE}.sha512"
	fi
	if [ "x${valid}" != "xy" -a "x${exist}" = "xy" ]
	then
		rm -fv "${SRCFILE}"
	fi
	popd
	test "x$valid" = "xy" && return 0 || return 1
}

do_prepare_git_source()
{
	if [ -z "${CRENGINE_NG_GIT_CLONE_DIR}" ]
	then
		return 1
	fi

	local clone_dir
	clone_dir=`realpath -m "${CRENGINE_NG_GIT_CLONE_DIR}"`
	if [ ! -d "${clone_dir}" ]
	then
		if [ -z "${CRENGINE_NG_GIT_URL}" ]
		then
			echo "CRENGINE_NG_GIT_URL is empty, cannot clone source"
			return 1
		fi
		git clone "${CRENGINE_NG_GIT_URL}" "${clone_dir}" || return 1
	else
		# If directory exists but is not a git repo, only auto-clone if it is empty.
		if [ ! -e "${clone_dir}/.git" ]
		then
			if [ -z "${CRENGINE_NG_GIT_URL}" ]
			then
				echo "${clone_dir} exists but is not a git repository and CRENGINE_NG_GIT_URL is empty"
				return 1
			fi
			if [ -z "$(ls -A "${clone_dir}")" ]
			then
				rmdir "${clone_dir}" || return 1
				git clone "${CRENGINE_NG_GIT_URL}" "${clone_dir}" || return 1
			else
				echo "${clone_dir} exists, is not a git repository, and is not empty"
				return 1
			fi
		fi
	fi

	local repo_root
	repo_root=$(git -C "${clone_dir}" rev-parse --show-toplevel 2>/dev/null) || return 1
	if [ "x${repo_root}" != "x${clone_dir}" ]
	then
		echo "${clone_dir} does not point to its own git repository root"
		return 1
	fi

	local remote="${CRENGINE_NG_GIT_REMOTE}"
	local ref="${CRENGINE_NG_GIT_REF}"
	[ -z "${remote}" ] && remote="origin"
	[ -z "${ref}" ] && ref="main"

	if _var_value_is_true "${CRENGINE_NG_GIT_CLONE_UPDATE}"
	then
		git -C "${clone_dir}" fetch "${remote}" || return 1
	fi

	git -C "${clone_dir}" checkout "${ref}" || return 1

	mkdir -p "${tmpd}" || return 1
	rm -rf "${tmpd}/${SRCDIR}"
	ln -s "${clone_dir}" "${tmpd}/${SRCDIR}" || return 1

	return 0
}

do_resolve_source_dir()
{
	local base="${tmpd}/${SRCDIR}"
	if [ -f "${base}/CMakeLists.txt" ]
	then
		cre_source_dir="${base}"
		return 0
	fi
	if [ -f "${base}/crengine/CMakeLists.txt" ]
	then
		cre_source_dir="${base}/crengine"
		return 0
	fi
	if [ -f "${base}/crengine-ng/CMakeLists.txt" ]
	then
		cre_source_dir="${base}/crengine-ng"
		return 0
	fi
	echo "Cannot locate CMakeLists.txt in source tree: ${base}"
	return 1
}

do_unpack()
{
	local tar_verbose_opts=
	local rm_verbose_opts=
	if [ "x${verbose_mode}" = "xyes" ]
	then
		tar_verbose_opts="-v"
		rm_verbose_opts="-v"
	fi
	pushd "$tmpd"
	local ret=
	test -f "${SRCDIR}" && exist=y
	if [ ! -d "${SRCDIR}" ]
	then
		tar -xj ${tar_verbose_opts} -f ${SRCFILE}
		ret=$?
	else
		ret=0
	fi
	if [ $ret -ne 0 ]
	then
		rm -rf ${rm_verbose_opts} ./${SRCDIR}
	fi
	popd
	return $ret
}

do_clean()
{
	local rm_verbose_opts=
	local cmake_verbose_opts=
	if [ "x${verbose_mode}" = "xyes" ]
	then
		rm_verbose_opts="-v"
		cmake_verbose_opts="--verbose"
	fi
	rm -f ${rm_verbose_opts} *.log
	if [ ! -f "CMakeCache.txt" ]
	then
		return 0
	fi
	if [ ! -f "build.ninja" -a ! -f "Makefile" ]
	then
		return 0
	fi
	cmake --build . --target=clean ${cmake_verbose_opts}
	return $?
}

do_configure()
{
	local cmake_user_args=
	cmake_user_args="${CRENGINE_CMAKE_EXTRA_ARGS}"
	# We cannot set CMAKE_FIND_ROOT_PATH_MODE_LIBRARY to "BOTH" 
	# because there is a risk that libraries from the host system 
	# will be found instead of the CMAKE_PREFIX_PATH path.
	# Therefore, specifying CMAKE_PREFIX_PATH does not make sense.
	cmake -G "${CMAKE_GENERATOR}" \
		-DCMAKE_BUILD_TYPE=${cmake_build_type} \
		-DCMAKE_INSTALL_PREFIX="${prefix}" \
		${cmake_add_args} \
		-DPNG_PNG_INCLUDE_DIR="${libs_prefix}/include/" \
		-DPNG_LIBRARY="${libs_prefix}/lib/libpng16.a" \
		-DJPEG_INCLUDE_DIR="${libs_prefix}/include/" \
		-DJPEG_LIBRARY="${libs_prefix}/lib/libjpeg.a" \
		-DWebP_INCLUDE_DIR="${libs_prefix}/include/" \
		-DWebP_LIBRARY="${libs_prefix}/lib/libwebp.a" \
		-DWebPDemux_LIBRARY="${libs_prefix}/lib/libwebpdemux.a" \
		-DFREETYPE_INCLUDE_DIRS="${libs_prefix}/include/freetype2" \
		-DFREETYPE_LIBRARY="${libs_prefix}/lib/libfreetype.a" \
		-DHarfBuzz_INCLUDE_DIR="${libs_prefix}/include/harfbuzz" \
		-DHarfBuzz_INCLUDE_DIRS="${libs_prefix}/include/harfbuzz" \
		-DHarfBuzz_LIBRARY="${libs_prefix}/lib/libharfbuzz.a" \
		-DHARFBUZZ_HB_FT_H_FILE="${libs_prefix}/include/harfbuzz/hb-ft.h" \
		-DFRIBIDI_INCLUDE_DIR="${libs_prefix}/include/fribidi" \
		-DFRIBIDI_LIBRARY="${libs_prefix}/lib/libfribidi.a" \
		-DLIBUNIBREAK_INCLUDE_DIR="${libs_prefix}/include/" \
		-DLIBUNIBREAK_LIBRARY="${libs_prefix}/lib/libunibreak.a" \
		-DZSTD_INCLUDE_DIR="${libs_prefix}/include/" \
		-DZSTD_LIBRARY="${libs_prefix}/lib/libzstd.a" \
		-DUTF8PROC_INCLUDE_DIR="${libs_prefix}/include/" \
		-DUTF8PROC_LIBRARY="${libs_prefix}/lib/libutf8proc.a" \
		-DCRE_BUILD_SHARED=OFF \
		-DCRE_BUILD_STATIC=ON \
		-DADD_DEBUG_EXTRA_OPTS=OFF \
		-DDOC_DATA_COMPRESSION_LEVEL=3 \
		-DDOC_BUFFER_SIZE=0x1000000 \
		-DENABLE_LARGEFILE_SUPPORT=ON \
		-DUSE_COLOR_BACKBUFFER=ON \
		-DUSE_LOCALE_DATA=ON \
		-DLDOM_USE_OWN_MEM_MAN=OFF \
		-DWITH_LIBPNG=ON \
		-DWITH_LIBJPEG=ON \
		-DWITH_LIBWEBP=ON \
		-DWITH_FREETYPE=ON \
		-DWITH_HARFBUZZ=ON \
		-DWITH_LIBUNIBREAK=ON \
		-DWITH_FRIBIDI=ON \
		-DWITH_ZSTD=ON \
		-DWITH_UTF8PROC=ON \
		-DWITH_POPPLER=ON \
		-DPOPPLER_CPP_INCLUDE_DIR="${libs_prefix}/include" \
		-DPOPPLER_CPP_LIBRARY="${libs_prefix}/lib/libpoppler-cpp.a" \
		-DPOPPLER_CORE_LIBRARY="${libs_prefix}/lib/libpoppler.a" \
		-DUSE_GIF=ON \
		-DUSE_NANOSVG=ON \
		-DUSE_CHM=ON \
		-DUSE_ANTIWORD=ON \
		-DUSE_FONTCONFIG=OFF \
		-DUSE_SHASUM=ON \
		-DUSE_CMARK_GFM=OFF \
		-DUSE_MD4C=ON \
		-DBUILD_TOOLS=OFF \
		-DENABLE_UNITTESTING=OFF \
		-DENABLE_LTO=OFF \
		${cmake_user_args} \
		"${cre_source_dir}" 2>&1 | tee conf.log
	local configure_status=${PIPESTATUS[0]}
	if [ ${configure_status} -ne 0 ]
	then
		dump_log_tail conf.log
	fi
	return ${configure_status}
}

do_make()
{
	local cmake_verbose_opts=
	if [ "x${verbose_mode}" = "xyes" ]
	then
		cmake_verbose_opts="--verbose"
	fi
	cmake --build . ${MAKE_OPTS} ${cmake_verbose_opts} 2>&1 | tee make.log
	local make_status=${PIPESTATUS[0]}
	if [ ${make_status} -ne 0 ]
	then
		dump_log_tail make.log
	fi
	return ${make_status}
}

do_install()
{
	local cmake_verbose_opts=
	if [ "x${verbose_mode}" = "xyes" ]
	then
		cmake_verbose_opts="--verbose"
	fi
	cmake --build . ${MAKE_OPTS} --target=install ${cmake_verbose_opts} 2>&1 | tee install.log
	local install_status=${PIPESTATUS[0]}
	if [ ${install_status} -ne 0 ]
	then
		echo "install failed in $(pwd)/install.log"
		dump_log_tail install.log
		return ${install_status}
	fi
	local installed_include_dir="${prefix}/include/crengine-ng"
	local crimageinfo_src=
	local candidate
	for candidate in \
		"${cre_source_dir}/include/crimageinfo.h" \
		"${cre_source_dir}/crengine/include/crimageinfo.h" \
		"${cre_source_dir}/crengine-ng/include/crimageinfo.h" \
		"${cre_source_dir}/crengine/crimageinfo.h"
	do
		if [ -f "${candidate}" ]
		then
			crimageinfo_src="${candidate}"
			break
		fi
	done
	if [ -n "${crimageinfo_src}" ]
	then
		mkdir -p "${installed_include_dir}" || return 1
		cp -f "${crimageinfo_src}" "${installed_include_dir}/crimageinfo.h" || return 1
	fi
	return 0
}

do_strip()
{
	local strip_verbose_opts=
	if [ "x${verbose_mode}" = "xyes" ]
	then
		strip_verbose_opts="-v"
	fi
	local target1="${prefix}/lib/libcrengine-ng.a"
	local target2="${prefix}/lib/libcrengine-ng.so"
	local strip_exe=
	local strip_args="--strip-debug ${strip_verbose_opts}"
	local have_strip=
	case "${arch}" in
	"arm64-v8a")
		strip_exe="${ANDROID_TOOLCHAIN_PATH_BIN}/aarch64-linux-android-strip"
		;;
	"armeabi-v7a")
		strip_exe="${ANDROID_TOOLCHAIN_PATH_BIN}/arm-linux-androideabi-strip"
		;;
	"x86_64")
		strip_exe="${ANDROID_TOOLCHAIN_PATH_BIN}/x86_64-linux-android-strip"
		;;
	"x86")
		strip_exe="${ANDROID_TOOLCHAIN_PATH_BIN}/i686-linux-android-strip"
		;;
	esac
	which ${strip_exe} > /dev/null 2>&1 && have_strip=yes
	if [ "x${have_strip}" != "xyes" ]
	then
		strip_exe="${ANDROID_TOOLCHAIN_PATH_BIN}/llvm-objcopy"
		strip_args="--strip-debug"
		which ${strip_exe} > /dev/null 2>&1 && have_strip=yes
	fi
	if [ "x${have_strip}" != "xyes" ]
	then
		echo "I'm sorry, 'strip' tool not found, skipping..."
		return 0
	fi
	if [ -f "${target1}" ]
	then
		${strip_exe} $strip_args "${target1}" 2>&1 | tee strip-debug.log
	fi
	if [ -f "${target2}" ]
	then
		${strip_exe} $strip_args "${target2}" 2>&1 | tee -a strip-debug.log
	fi
}

mkdir -p "${tmpd}" || die "mkdir failed!"
tmpd=`realpath ${tmpd}`
if do_prepare_git_source
then
	echo "Using git source: ${tmpd}/${SRCDIR}"
else
	do_fetch || die "fetch failed!"
	do_unpack || die "unpack failed"
fi
do_resolve_source_dir || die "source layout check failed"
echo "Using cmake source dir: ${cre_source_dir}"

which ninja > /dev/null 2>&1 && have_ninja=yes
if [ "x${have_ninja}" = "xyes" ]
then
	CMAKE_GENERATOR="Ninja"
fi
if [ -z "${CMAKE_GENERATOR}" ]
then
	case "${ANDROID_NDK_HOST_TAG}" in
	windows-*)
		case "$SHELL" in
		*bash|*sh)
			CMAKE_GENERATOR="MSYS Makefiles"
			;;
		*)
			CMAKE_GENERATOR="MinGW Makefiles"
			;;
		esac
		;;
	*)
		CMAKE_GENERATOR="Unix Makefiles"
		;;
	esac
fi
export CMAKE_GENERATOR

for arch in $arch_list
do
	prefix="${prefix_prefix}/${arch}"
	build_dir="${buildfir_prefix}-${arch}"
	if [ ! -d "${build_dir}" ]
	then
		mkdir "${build_dir}" || die "mkdir failed!"
	fi
	pushd "${build_dir}"

	case "${arch}" in
	"arm64-v8a")
		libs_prefix="${libs_prefix_base}/${arm64_thirdparty}"
		;;
	"armeabi-v7a")
		libs_prefix="${libs_prefix_base}/${armeabi_v7a_thirdparty}"
		;;
	"x86_64")
		libs_prefix="${libs_prefix_base}/${x86_64_thirdparty}"
		;;
	"x86")
		libs_prefix="${libs_prefix_base}/${x86_thirdparty}"
		;;
	esac

	export PKG_CONFIG_PATH="${libs_prefix}/lib/pkgconfig"
	if [ -z "${ANDROID_NDK_ROOT}" ]
	then
		# Auto-detect latest NDK if not specified
		if [ -d "${ANDROID_HOME}/ndk" ]; then
			LATEST_NDK=$(ls -1 "${ANDROID_HOME}/ndk" | sort -V | tail -n 1)
			ANDROID_NDK_ROOT="${ANDROID_HOME}/ndk/${LATEST_NDK}"
		elif [ -d "${ANDROID_HOME}/ndk-bundle" ]; then
			ANDROID_NDK_ROOT="${ANDROID_HOME}/ndk-bundle"
		else
			die "NDK not found in ${ANDROID_HOME}/ndk or ${ANDROID_HOME}/ndk-bundle"
		fi
	else
		if [ ! -d "${ANDROID_NDK_ROOT}" ]
		then
			echo "Path in ANDROID_NDK_ROOT does not exist!"
			echo "ANDROID_NDK_ROOT=${ANDROID_NDK_ROOT}"
			die "abort"
		fi
	fi
	cmake_toolchain_file=${ANDROID_NDK_ROOT}/build/cmake/android.toolchain.cmake
	if [ -z "${ANDROID_CMAKE}" ]
	then
		if [ -d "${ANDROID_HOME}/cmake" ]; then
			LATEST_CMAKE=$(ls -1 "${ANDROID_HOME}/cmake" | sort -V | tail -n 1)
			ANDROID_CMAKE="${ANDROID_HOME}/cmake/${LATEST_CMAKE}"
		else
			# fallback to system cmake
			ANDROID_CMAKE=$(which cmake | xargs dirname | xargs dirname)
		fi
	fi
	cmake_add_args="-DCMAKE_TOOLCHAIN_FILE=${cmake_toolchain_file} -DANDROID_ABI=${arch} -DANDROID_PLATFORM=android-21 -DANDROID_STL=c++_static -DZLIB_LIBRARY=z"
	if [ -z "${ANDROID_PAGE_SIZE_16K}" ]
	then
		case "${arch}" in
		arm64-v8a|x86_64)
			ANDROID_PAGE_SIZE_16K=yes
			;;
		esac
	fi
	if _var_value_is_true "${ANDROID_PAGE_SIZE_16K}"
	then
		cmake_add_args="${cmake_add_args} -DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON"
	fi
	export cmake_add_args
	export prefix
	export libs_prefix

	if [ "x${clean_mode}" = "xyes" ]
	then
		do_clean || warn "cleanup failed!"
	fi
	do_configure || die "configure failed!"
	do_make || die "make failed!"
	do_install || die "install failed!"
	if [ "x${buildtype}" = "xrelease" ]
	then
		do_strip || die "strip failed!"
	fi

	popd

	# Cleanup
	rm_verbose_opts=
	if [ "x${verbose_mode}" = "xyes" ]
	then
		rm_verbose_opts="-v"
	fi
	if [ "x${clean_mode}" = "xyes" ]
	then
		rm -rf ${rm_verbose_opts} "./${build_dir}"
	fi
done
