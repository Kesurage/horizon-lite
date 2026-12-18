// CodeLove preview-only console shim, GPL-3.0-only.
// Fixes the "no live logs, only FPS" root cause: when stdout is dup2'd to
// a pipe (NativeRuntimeConsole), C stdio switches to full block buffering,
// so LuaJIT's fwrite(stdout) in print() sits in a 4KB buffer until exit.
// Installing this shim as a static initializer of liblove makes every
// print()/error line hit the pipe immediately. Link-time initialization
// runs before main() — before the runtime can print anything.
#pragma once
#include <cstdio>

// Fixes the "no live logs, only FPS" root cause: when stdout is dup2'd to
// a pipe (NativeRuntimeConsole), C stdio switches to full block buffering,
// so LuaJIT's fwrite(stdout) in print() sits in a 4KB buffer until exit.
// Including this header in a translation unit of liblove installs a static
// initializer that makes every print()/error line hit the pipe immediately.
// Link-time initialization runs before main() — before the runtime can
// print anything at all.
namespace codelove_console {
struct ConsoleShim {
    ConsoleShim()
    {
        // Unbuffered is the robust choice for a pipe: each print line is one
        // write syscall (a few bytes) — negligible cost for log volume, and
        // it also removes putchar('\n') flush staleness.
        setvbuf(stdout, nullptr, _IONBF, 0);
        setvbuf(stderr, nullptr, _IONBF, 0);
    }
};
} // namespace codelove_console

// INSTALLED_BY_CMAKE — see app/src/main/cpp/CMakeLists.txt. The generated
// wrap_Graphics.cpp translation unit includes this header; the shim object
// below therefore lives in love_graphics_root and initializes at load.
#ifndef CODELOVE_CONSOLE_SHIM_GUARD
#define CODELOVE_CONSOLE_SHIM_GUARD
namespace codelove_console { static ConsoleShim consoleShim; }
#endif
