cmake_minimum_required(VERSION 3.18.1)
project(phase0)
# The app's own JNI library, an unchanged copy
add_subdirectory(${CMAKE_CURRENT_SOURCE_DIR}/../../../../../native-src/app/src/engines/crengine-ng/cpp app)
# The same without the line that reads /system/fonts
add_subdirectory(${CMAKE_CURRENT_SOURCE_DIR}/../../../../../native-src/cpp-nosys nosys)
