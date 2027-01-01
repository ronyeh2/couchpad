cmake_minimum_required(VERSION 3.22)
project(couchpad C)
# An executable, named like a library so that Android unpacks it where the adb shell user may run it.
add_executable(couchpad main.c gamepad.c virtual.c profile.c mapper.c)
set_target_properties(couchpad PROPERTIES PREFIX "lib" SUFFIX ".so" C_STANDARD 11 C_EXTENSIONS ON)
target_compile_definitions(couchpad PRIVATE _GNU_SOURCE)
target_compile_options(couchpad PRIVATE -Wall -Wextra -Werror)
target_link_options(couchpad PRIVATE -Wl,-z,max-page-size=16384)
target_link_libraries(couchpad m)
