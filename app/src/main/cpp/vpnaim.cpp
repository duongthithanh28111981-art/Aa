#include <jni.h>
#include <math.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <unistd.h>
#include <fcntl.h>
#include <dirent.h>
#include <pthread.h>
#include <sys/uio.h>
#include <sys/syscall.h>
#include <time.h>
#include <android/log.h>

#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, "VpnAimVN", __VA_ARGS__)
#define PI 3.14159265358979323846f

struct Vec3 {
    float x, y, z;
    Vec3() : x(0), y(0), z(0) {}
    Vec3(float _x, float _y, float _z) : x(_x), y(_y), z(_z) {}
    Vec3 operator-(const Vec3& o) const { return Vec3(x - o.x, y - o.y, z - o.z); }
    float Distance(const Vec3& o) const { return sqrtf((x-o.x)*(x-o.x)+(y-o.y)*(y-o.y)+(z-o.z)*(z-o.z)); }
};

namespace Offsets {
    uintptr_t CurrentMatch = 0x50;
    uintptr_t LocalPlayer = 0x94;
    uintptr_t DictionaryEntities = 0x68;
    uintptr_t Player_IsDead = 0x50;
    uintptr_t Player_ShadowBase = 0x18B8;
    uintptr_t MainCameraTransform = 0x24C;
    uintptr_t AimRotation = 0x400;
    uintptr_t Bone_Head = 0xAC;
    uintptr_t Bone_Neck = 0xB4;
    uintptr_t Bone_Chest = 0x88;
}

static volatile bool g_aimBot = false;
static volatile bool g_aimNeck = false;
static volatile bool g_lightAim = false;
static volatile bool g_antiBan = true;
static float g_fov = 120.0f;
static float g_smoothBot = 0.45f;
static float g_smoothNeck = 0.35f;
static float g_lightAimFactor = 0.20f;
static pid_t g_gamePid = -1;
static uintptr_t g_libil2cppBase = 0;
static pthread_t g_thread;
static volatile bool g_running = false;
static bool g_threadStarted = false;
static unsigned int g_seed = 0;
static uint64_t g_lastScanTime = 0;
static uint64_t g_lastCheckTime = 0;

unsigned int fastRand() {
    g_seed = g_seed * 1103515245 + 12345;
    return (unsigned int)(g_seed / 65536) % 32768;
}

uint64_t nowMs() {
    struct timespec ts;
    clock_gettime(CLOCK_MONOTONIC, &ts);
    return (uint64_t)ts.tv_sec * 1000ULL + ts.tv_nsec / 1000000ULL;
}

bool DetectFrida() {
    if (access("/data/local/tmp/frida-server", F_OK) == 0) return true;
    if (access("/data/local/tmp/re.frida.server", F_OK) == 0) return true;
    return false;
}

bool DetectDebugger() {
    char path[64];
    snprintf(path, sizeof(path), "/proc/%d/status", getpid());
    FILE* f = fopen(path, "r");
    if (!f) return false;
    char line[256];
    bool traced = false;
    while (fgets(line, sizeof(line), f)) {
        if (strstr(line, "TracerPid:") != NULL) {
            int pid = atoi(line + 10);
            if (pid != 0) traced = true;
            break;
        }
    }
    fclose(f);
    return traced;
}

int FindGamePid(const char* pkg) {
    DIR* dir = opendir("/proc");
    if (!dir) return -1;
    struct dirent* entry;
    int found = -1;
    while ((entry = readdir(dir)) != NULL) {
        if (entry->d_type != DT_DIR) continue;
        int pid = atoi(entry->d_name);
        if (pid <= 0) continue;
        char path[64];
        snprintf(path, sizeof(path), "/proc/%d/cmdline", pid);
        int fd = open(path, O_RDONLY);
        if (fd < 0) continue;
        char buf[256] = {0};
        ssize_t n = read(fd, buf, sizeof(buf) - 1);
        close(fd);
        if (n > 0 && strstr(buf, pkg) != NULL) {
            found = pid;
            break;
        }
    }
    closedir(dir);
    return found;
}

uintptr_t FindLibBase(pid_t pid, const char* libName) {
    char path[64];
    snprintf(path, sizeof(path), "/proc/%d/maps", pid);
    FILE* f = fopen(path, "r");
    if (!f) return 0;
    char line[512];
    uintptr_t base = 0;
    while (fgets(line, sizeof(line), f)) {
        if (strstr(line, libName) != NULL) {
            base = (uintptr_t)strtoull(line, NULL, 16);
            break;
        }
    }
    fclose(f);
    return base;
}

bool ReadRemoteMem(pid_t pid, uintptr_t addr, void* buf, size_t size) {
    if (pid <= 0 || !addr) return false;
    struct iovec local = { buf, size };
    struct iovec remote = { (void*)addr, size };
    return process_vm_readv(pid, &local, 1, &remote, 1, 0) == (ssize_t)size;
}

bool WriteRemoteMem(pid_t pid, uintptr_t addr, void* buf, size_t size) {
    if (pid <= 0 || !addr) return false;
    struct iovec local = { buf, size };
    struct iovec remote = { (void*)addr, size };
    return process_vm_writev(pid, &local, 1, &remote, 1, 0) == (ssize_t)size;
}

template<typename T>
T ReadMem(uintptr_t addr) {
    T val;
    if (!ReadRemoteMem(g_gamePid, addr, &val, sizeof(T))) memset(&val, 0, sizeof(T));
    return val;
}

template<typename T>
void WriteMem(uintptr_t addr, T val) {
    WriteRemoteMem(g_gamePid, addr, &val, sizeof(T));
}

Vec3 CalcAngle(Vec3 cam, Vec3 target) {
    Vec3 dir = target - cam;
    float hyp = sqrtf(dir.x * dir.x + dir.z * dir.z);
    Vec3 ang;
    ang.x = atan2f(dir.z, dir.x) * (180.0f / PI);
    ang.y = -atan2f(dir.y, hyp) * (180.0f / PI);
    ang.z = 0.0f;
    return ang;
}

void SmoothAngle(Vec3& cur, Vec3 target, float smooth) {
    if (g_lightAim) smooth = g_lightAimFactor;
    cur.x += (target.x - cur.x) * smooth;
    cur.y += (target.y - cur.y) * smooth;
    cur.z += (target.z - cur.z) * smooth;
    if (g_antiBan) {
        cur.x += ((float)(fastRand() % 100) - 50.0f) * 0.0001f;
        cur.y += ((float)(fastRand() % 100) - 50.0f) * 0.0001f;
    }
}

void* AimLoop(void* arg) {
    while (g_running) {
        usleep(10000);

        uint64_t now = nowMs();
        if (g_antiBan && (now - g_lastCheckTime > 5000)) {
            g_lastCheckTime = now;
            if (DetectFrida() || DetectDebugger()) {
                g_aimBot = false;
                g_aimNeck = false;
            }
        }

        if (!g_aimBot && !g_aimNeck) continue;

        if (g_gamePid <= 0) {
            if (now - g_lastScanTime < 3000) continue;
            g_lastScanTime = now;
            g_gamePid = FindGamePid("com.garena.ffvn");
            if (g_gamePid > 0) {
                g_libil2cppBase = FindLibBase(g_gamePid, "libil2cpp.so");
                LOGI("FF VN PID: %d, base: 0x%lx", g_gamePid, (unsigned long)g_libil2cppBase);
            }
            continue;
        }

        if (kill(g_gamePid, 0) != 0) {
            g_gamePid = -1;
            g_libil2cppBase = 0;
            continue;
        }

        if (!g_libil2cppBase) {
            g_libil2cppBase = FindLibBase(g_gamePid, "libil2cpp.so");
            if (!g_libil2cppBase) continue;
        }

        uintptr_t match = ReadMem<uintptr_t>(g_libil2cppBase + Offsets::CurrentMatch);
        if (!match) continue;

        uintptr_t localPlayer = ReadMem<uintptr_t>(match + Offsets::LocalPlayer);
        if (!localPlayer) continue;

        Vec3 camPos = ReadMem<Vec3>(localPlayer + Offsets::MainCameraTransform);
        uintptr_t aimRot = ReadMem<uintptr_t>(localPlayer + Offsets::AimRotation);
        if (!aimRot) continue;

        uintptr_t dict = ReadMem<uintptr_t>(match + Offsets::DictionaryEntities);
        if (!dict) continue;

        int count = ReadMem<int>(dict + 0x28);
        if (count <= 0 || count > 200) continue;
        uintptr_t list = ReadMem<uintptr_t>(dict + 0x20);
        if (!list) continue;

        Vec3 bestTarget = {0, 0, 0};
        float bestDist = g_fov;

        for (int i = 0; i < count && i < 50; i++) {
            uintptr_t player = ReadMem<uintptr_t>(list + (i * 0x18) + 0x8);
            if (!player || player == localPlayer) continue;
            if (ReadMem<bool>(player + Offsets::Player_IsDead)) continue;

            uintptr_t shadow = ReadMem<uintptr_t>(player + Offsets::Player_ShadowBase);
            if (!shadow) continue;

            Vec3 bonePos;
            if (g_aimNeck) {
                bonePos = ReadMem<Vec3>(shadow + Offsets::Bone_Neck);
            } else if (g_aimBot) {
                bonePos = ReadMem<Vec3>(shadow + Offsets::Bone_Head);
            } else {
                bonePos = ReadMem<Vec3>(shadow + Offsets::Bone_Chest);
            }

            float dist = camPos.Distance(bonePos);
            if (dist < bestDist) {
                bestDist = dist;
                bestTarget = bonePos;
            }
        }

        if (bestTarget.x != 0 && bestTarget.y != 0 && bestTarget.z != 0) {
            Vec3 targetAngle = CalcAngle(camPos, bestTarget);
            Vec3 currentAngle = ReadMem<Vec3>(aimRot);

            if (g_aimNeck) {
                SmoothAngle(currentAngle, targetAngle, g_smoothNeck);
            } else if (g_aimBot) {
                SmoothAngle(currentAngle, targetAngle, g_smoothBot);
            }

            WriteMem<Vec3>(aimRot, currentAngle);
        }
    }
    return nullptr;
}

void ensureThread() {
    if (!g_threadStarted) {
        g_running = true;
        if (pthread_create(&g_thread, nullptr, AimLoop, nullptr) == 0) {
            g_threadStarted = true;
        }
    }
}

extern "C" {

JNIEXPORT void JNICALL
Java_com_ducthang_vpnaim_VpnAimService_nativeInitAim(JNIEnv* env, jclass clazz) {
    g_gamePid = -1;
    g_libil2cppBase = 0;
    g_seed = (unsigned int)time(NULL);
    g_lastScanTime = 0;
    g_lastCheckTime = 0;
    ensureThread();
    LOGI("Native Init");
}

JNIEXPORT void JNICALL
Java_com_ducthang_vpnaim_VpnAimService_nativeSetAimBot(JNIEnv* env, jclass clazz, jboolean enable) {
    g_aimBot = enable;
    if (g_aimBot) ensureThread();
}

JNIEXPORT void JNICALL
Java_com_ducthang_vpnaim_VpnAimService_nativeSetAimNeck(JNIEnv* env, jclass clazz, jboolean enable) {
    g_aimNeck = enable;
    if (g_aimNeck) ensureThread();
}

JNIEXPORT void JNICALL
Java_com_ducthang_vpnaim_VpnAimService_nativeSetLightAim(JNIEnv* env, jclass clazz, jboolean enable) {
    g_lightAim = enable;
}

JNIEXPORT void JNICALL
Java_com_ducthang_vpnaim_VpnAimService_nativeSetAntiBan(JNIEnv* env, jclass clazz, jboolean enable) {
    g_antiBan = enable;
}

JNIEXPORT void JNICALL
Java_com_ducthang_vpnaim_VpnAimService_nativeSetFov(JNIEnv* env, jclass clazz, jint fov) {
    g_fov = (float)fov;
}

JNIEXPORT void JNICALL
Java_com_ducthang_vpnaim_VpnAimService_nativeStopAll(JNIEnv* env, jclass clazz) {
    g_aimBot = false;
    g_aimNeck = false;
    g_lightAim = false;
    g_running = false;
}

}
