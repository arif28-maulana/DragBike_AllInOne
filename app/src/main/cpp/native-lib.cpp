#include <jni.h>
#include <android/log.h>
#include <dlfcn.h>
#include <sys/mman.h>
#include <unistd.h>

#include <cstdint>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <fstream>
#include <iomanip>
#include <mutex>
#include <sstream>
#include <string>

#define LOG_TAG "DragBikeModNative"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

namespace {

struct ModState {
    int32_t rpmLimit = 10000;
    float torqueMultiplier = 1.0f;
    int32_t maxSpeedCap = 150;
    bool modeD = false;
    bool modeE = false;

    uintptr_t offsetA = 0; // RPM Limit RVA
    uintptr_t offsetB = 0; // Torque Multiplier RVA
    uintptr_t offsetC = 0; // Max Speed Cap RVA
    uintptr_t offsetD = 0; // Currency Test Flag RVA
};

std::mutex g_stateMutex;
ModState g_state;

// Minimal IL2CPP opaque types and function pointer typedefs
using Il2CppDomain = void;
using Il2CppAssembly = void;
using Il2CppImage = void;
using Il2CppClass = void;

struct Il2CppMethodInfo {
    void* methodPointer;
    void* invoker_method;
    const char* name;
};

using FnDomainGet = Il2CppDomain* (*)();
using FnDomainGetAssemblies = const Il2CppAssembly** (*)(const Il2CppDomain* domain, size_t* size);
using FnAssemblyGetImage = const Il2CppImage* (*)(const Il2CppAssembly* assembly);
using FnImageGetClassCount = size_t (*)(const Il2CppImage* image);
using FnImageGetClass = const Il2CppClass* (*)(const Il2CppImage* image, size_t index);
using FnClassGetMethods = const Il2CppMethodInfo* (*)(const Il2CppClass* klass, void** iter);
using FnClassGetName = const char* (*)(const Il2CppClass* klass);
using FnClassGetNamespace = const char* (*)(const Il2CppClass* klass);
using FnImageGetName = const char* (*)(const Il2CppImage* image);
using FnMethodGetName = const char* (*)(const Il2CppMethodInfo* method);

/**
 * Scans /proc/self/maps to locate the base address of a loaded shared library.
 */
uintptr_t findLibraryBase(const char* libraryName) {
    std::ifstream maps("/proc/self/maps");
    if (!maps.is_open()) {
        LOGE("Failed to open /proc/self/maps");
        return 0;
    }

    std::string line;
    while (std::getline(maps, line)) {
        if (line.find(libraryName) != std::string::npos) {
            size_t dashPos = line.find('-');
            if (dashPos != std::string::npos) {
                std::string startHex = line.substr(0, dashPos);
                uintptr_t base = static_cast<uintptr_t>(std::strtoull(startHex.c_str(), nullptr, 16));
                if (base != 0) {
                    return base;
                }
            }
        }
    }
    return 0;
}

/**
 * Queries the original page protection flags from /proc/self/maps for a given address.
 */
int queryPageProtection(uintptr_t addr) {
    std::ifstream maps("/proc/self/maps");
    if (!maps.is_open()) {
        return PROT_READ | PROT_EXEC;
    }

    std::string line;
    while (std::getline(maps, line)) {
        uintptr_t start = 0;
        uintptr_t end = 0;
        char perms[5] = {0};
        if (std::sscanf(line.c_str(), "%lx-%lx %4s", &start, &end, perms) == 3) {
            if (addr >= start && addr < end) {
                int prot = 0;
                if (perms[0] == 'r') prot |= PROT_READ;
                if (perms[1] == 'w') prot |= PROT_WRITE;
                if (perms[2] == 'x') prot |= PROT_EXEC;
                return prot != 0 ? prot : (PROT_READ | PROT_EXEC);
            }
        }
    }
    return PROT_READ | PROT_EXEC;
}

/**
 * Safely writes bytes to target virtual memory using page-aligned mprotect + memcpy.
 */
bool patchMemory(uintptr_t targetAddr, const void* data, size_t size) {
    if (targetAddr == 0 || data == nullptr || size == 0) {
        return false;
    }

    const long pageSize = sysconf(_SC_PAGESIZE);
    if (pageSize <= 0) {
        return false;
    }

    const uintptr_t pageMask = ~(static_cast<uintptr_t>(pageSize) - 1);
    const uintptr_t pageStart = targetAddr & pageMask;
    const uintptr_t pageEnd = (targetAddr + size + static_cast<uintptr_t>(pageSize) - 1) & pageMask;
    const size_t regionSize = pageEnd - pageStart;

    const int originalProt = queryPageProtection(targetAddr);

    if (mprotect(reinterpret_cast<void*>(pageStart), regionSize, PROT_READ | PROT_WRITE | PROT_EXEC) != 0) {
        LOGE("mprotect RWX failed at 0x%lx", static_cast<unsigned long>(targetAddr));
        return false;
    }

    std::memcpy(reinterpret_cast<void*>(targetAddr), data, size);
    __builtin___clear_cache(
        reinterpret_cast<char*>(targetAddr),
        reinterpret_cast<char*>(targetAddr + size)
    );

    if (mprotect(reinterpret_cast<void*>(pageStart), regionSize, originalProt) != 0) {
        LOGW("Failed to restore protection at 0x%lx", static_cast<unsigned long>(targetAddr));
    }

    return true;
}

bool patchInt32AtOffset(uintptr_t base, uintptr_t offset, int32_t value) {
    if (base == 0 || offset == 0) return false;
    return patchMemory(base + offset, &value, sizeof(value));
}

bool patchFloatAtOffset(uintptr_t base, uintptr_t offset, float value) {
    if (base == 0 || offset == 0) return false;
    return patchMemory(base + offset, &value, sizeof(value));
}

/**
 * Patches an ARM64 32-bit instruction or instruction pair at base + offset.
 * Example: MOV W0, #1; RET (0x52800020, 0xD65F03C0)
 */
bool patchArm64BoolReturn(uintptr_t base, uintptr_t offset, bool returnTrue) {
    if (base == 0 || offset == 0) return false;
    uint32_t insns[2];
    insns[0] = returnTrue ? 0x52800020U : 0x52800000U; // MOV W0, #1 or #0
    insns[1] = 0xD65F03C0U;                            // RET
    return patchMemory(base + offset, insns, sizeof(insns));
}

void applyActivePatchesLocked() {
    uintptr_t base = findLibraryBase("libil2cpp.so");
    if (base == 0) {
        return;
    }

    if (g_state.offsetA != 0) {
        patchInt32AtOffset(base, g_state.offsetA, g_state.rpmLimit);
    }
    if (g_state.offsetB != 0) {
        patchFloatAtOffset(base, g_state.offsetB, g_state.torqueMultiplier);
    }
    if (g_state.offsetC != 0) {
        patchInt32AtOffset(base, g_state.offsetC, g_state.maxSpeedCap);
    }
    if (g_state.offsetD != 0) {
        patchArm64BoolReturn(base, g_state.offsetD, g_state.modeD);
    }
}

template <typename Fn>
Fn resolveSymbol(void* handle, const char* name) {
    void* sym = dlsym(handle, name);
    if (!sym && handle != RTLD_DEFAULT) {
        sym = dlsym(RTLD_DEFAULT, name);
    }
    return reinterpret_cast<Fn>(sym);
}

std::string dumpIl2CppSymbols(const std::string& outputPath) {
    uintptr_t baseAddr = findLibraryBase("libil2cpp.so");
    if (baseAddr == 0) {
        return "Status: libil2cpp.so tidak ditemukan di /proc/self/maps (proses belum memuat modul IL2CPP).";
    }

    void* handle = dlopen("libil2cpp.so", RTLD_NOLOAD);
    if (!handle) {
        handle = RTLD_DEFAULT;
    }

    auto il2cpp_domain_get = resolveSymbol<FnDomainGet>(handle, "il2cpp_domain_get");
    auto il2cpp_domain_get_assemblies = resolveSymbol<FnDomainGetAssemblies>(handle, "il2cpp_domain_get_assemblies");
    auto il2cpp_assembly_get_image = resolveSymbol<FnAssemblyGetImage>(handle, "il2cpp_assembly_get_image");
    auto il2cpp_image_get_class_count = resolveSymbol<FnImageGetClassCount>(handle, "il2cpp_image_get_class_count");
    auto il2cpp_image_get_class = resolveSymbol<FnImageGetClass>(handle, "il2cpp_image_get_class");
    auto il2cpp_class_get_methods = resolveSymbol<FnClassGetMethods>(handle, "il2cpp_class_get_methods");

    if (!il2cpp_domain_get || !il2cpp_domain_get_assemblies || !il2cpp_assembly_get_image ||
        !il2cpp_image_get_class_count || !il2cpp_image_get_class || !il2cpp_class_get_methods) {
        return "Status: Gagal resolve simbol API IL2CPP via dlsym.";
    }

    auto il2cpp_class_get_name = resolveSymbol<FnClassGetName>(handle, "il2cpp_class_get_name");
    auto il2cpp_class_get_namespace = resolveSymbol<FnClassGetNamespace>(handle, "il2cpp_class_get_namespace");
    auto il2cpp_image_get_name = resolveSymbol<FnImageGetName>(handle, "il2cpp_image_get_name");
    auto il2cpp_method_get_name = resolveSymbol<FnMethodGetName>(handle, "il2cpp_method_get_name");

    Il2CppDomain* domain = il2cpp_domain_get();
    if (!domain) {
        return "Status: il2cpp_domain_get() mengembalikan null.";
    }

    std::ofstream out(outputPath, std::ios::out | std::ios::trunc);
    if (!out.is_open()) {
        return "Status: Gagal membuka file output: " + outputPath;
    }

    out << "// DragBikeMod Runtime IL2CPP Symbol Table\n";
    out << "// libil2cpp.so base: 0x" << std::hex << std::uppercase << baseAddr << std::dec << "\n\n";

    size_t assemblyCount = 0;
    const Il2CppAssembly** assemblies = il2cpp_domain_get_assemblies(domain, &assemblyCount);

    size_t totalClasses = 0;
    size_t totalMethods = 0;

    for (size_t i = 0; i < assemblyCount; ++i) {
        if (!assemblies[i]) continue;
        const Il2CppImage* image = il2cpp_assembly_get_image(assemblies[i]);
        if (!image) continue;

        const char* imgName = il2cpp_image_get_name ? il2cpp_image_get_name(image) : "UnknownAssembly";
        out << "// ============================================\n";
        out << "// Image: " << (imgName ? imgName : "Unknown") << "\n";
        out << "// ============================================\n\n";

        size_t classCount = il2cpp_image_get_class_count(image);
        for (size_t c = 0; c < classCount; ++c) {
            const Il2CppClass* klass = il2cpp_image_get_class(image, c);
            if (!klass) continue;
            ++totalClasses;

            const char* ns = il2cpp_class_get_namespace ? il2cpp_class_get_namespace(klass) : "";
            const char* clsName = il2cpp_class_get_name ? il2cpp_class_get_name(klass) : "UnnamedClass";

            if (ns && ns[0] != '\0') {
                out << "// Namespace: " << ns << "\n";
            }
            out << "class " << (clsName ? clsName : "UnnamedClass") << "\n{\n";

            void* iter = nullptr;
            const Il2CppMethodInfo* method = nullptr;
            while ((method = il2cpp_class_get_methods(klass, &iter)) != nullptr) {
                ++totalMethods;
                const char* mName = il2cpp_method_get_name ? il2cpp_method_get_name(method) : method->name;
                uintptr_t ptr = reinterpret_cast<uintptr_t>(method->methodPointer);
                uintptr_t rva = (ptr >= baseAddr) ? (ptr - baseAddr) : 0;

                out << "\t// RVA: 0x" << std::hex << std::uppercase << rva
                    << " | VA: 0x" << ptr << std::dec << "\n";
                out << "\tvoid " << (mName ? mName : "unknown_method") << "();\n";
            }
            out << "}\n\n";
        }
    }

    out.flush();
    out.close();

    std::ostringstream status;
    status << "Sukses! " << totalClasses << " kelas & " << totalMethods
           << " method diekspor ke:\n" << outputPath;
    return status.str();
}

} // namespace

extern "C" {

JNIEXPORT void JNICALL
Java_com_arif_dragbikemod_DragBikeMod_nativeSetParamA(JNIEnv*, jclass, jint rpmLimit) {
    std::lock_guard<std::mutex> lock(g_stateMutex);
    g_state.rpmLimit = static_cast<int32_t>(rpmLimit);
    uintptr_t base = findLibraryBase("libil2cpp.so");
    if (base != 0 && g_state.offsetA != 0) {
        patchInt32AtOffset(base, g_state.offsetA, g_state.rpmLimit);
    }
    LOGI("Param A (RPM Limit) = %d", g_state.rpmLimit);
}

JNIEXPORT void JNICALL
Java_com_arif_dragbikemod_DragBikeMod_nativeSetParamB(JNIEnv*, jclass, jfloat torqueMultiplier) {
    std::lock_guard<std::mutex> lock(g_stateMutex);
    g_state.torqueMultiplier = static_cast<float>(torqueMultiplier);
    uintptr_t base = findLibraryBase("libil2cpp.so");
    if (base != 0 && g_state.offsetB != 0) {
        patchFloatAtOffset(base, g_state.offsetB, g_state.torqueMultiplier);
    }
    LOGI("Param B (Torque Multiplier) = %.2fx", g_state.torqueMultiplier);
}

JNIEXPORT void JNICALL
Java_com_arif_dragbikemod_DragBikeMod_nativeSetParamC(JNIEnv*, jclass, jint maxSpeedCap) {
    std::lock_guard<std::mutex> lock(g_stateMutex);
    g_state.maxSpeedCap = static_cast<int32_t>(maxSpeedCap);
    uintptr_t base = findLibraryBase("libil2cpp.so");
    if (base != 0 && g_state.offsetC != 0) {
        patchInt32AtOffset(base, g_state.offsetC, g_state.maxSpeedCap);
    }
    LOGI("Param C (Max Speed Cap) = %d", g_state.maxSpeedCap);
}

JNIEXPORT void JNICALL
Java_com_arif_dragbikemod_DragBikeMod_nativeSetModeD(JNIEnv*, jclass, jboolean enabled) {
    std::lock_guard<std::mutex> lock(g_stateMutex);
    g_state.modeD = (enabled == JNI_TRUE);
    uintptr_t base = findLibraryBase("libil2cpp.so");
    if (base != 0 && g_state.offsetD != 0) {
        patchArm64BoolReturn(base, g_state.offsetD, g_state.modeD);
    }
    LOGI("Mode D (Currency Test Flag) = %s", g_state.modeD ? "ON" : "OFF");
}

JNIEXPORT void JNICALL
Java_com_arif_dragbikemod_DragBikeMod_nativeSetModeE(JNIEnv*, jclass, jboolean enabled) {
    std::lock_guard<std::mutex> lock(g_stateMutex);
    g_state.modeE = (enabled == JNI_TRUE);
    LOGI("Mode E (Traction Stabilizer) = %s", g_state.modeE ? "ON" : "OFF");
}

JNIEXPORT void JNICALL
Java_com_arif_dragbikemod_DragBikeMod_nativeSetOffsets(
    JNIEnv*, jclass, jlong offsetA, jlong offsetB, jlong offsetC, jlong offsetD) {
    std::lock_guard<std::mutex> lock(g_stateMutex);
    g_state.offsetA = static_cast<uintptr_t>(offsetA);
    g_state.offsetB = static_cast<uintptr_t>(offsetB);
    g_state.offsetC = static_cast<uintptr_t>(offsetC);
    g_state.offsetD = static_cast<uintptr_t>(offsetD);
    applyActivePatchesLocked();
    LOGI("Offsets updated: A=0x%lx B=0x%lx C=0x%lx D=0x%lx",
         static_cast<unsigned long>(g_state.offsetA),
         static_cast<unsigned long>(g_state.offsetB),
         static_cast<unsigned long>(g_state.offsetC),
         static_cast<unsigned long>(g_state.offsetD));
}

JNIEXPORT jstring JNICALL
Java_com_arif_dragbikemod_DragBikeMod_nativeExportSymbolTable(JNIEnv* env, jclass, jstring outputPath) {
    const char* pathChars = env->GetStringUTFChars(outputPath, nullptr);
    std::string pathStr = pathChars ? pathChars : "";
    if (pathChars) {
        env->ReleaseStringUTFChars(outputPath, pathChars);
    }

    std::string result = dumpIl2CppSymbols(pathStr);
    return env->NewStringUTF(result.c_str());
}

} // extern "C"
