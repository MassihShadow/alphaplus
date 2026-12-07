/* Alpha+ JNI wrapper around hev-socks5-tunnel.
 * Starts the tunnel on an already-created TUN file descriptor (from
 * VpnService.establish()) and forwards traffic to a local SOCKS5 proxy.
 */
#include <jni.h>
#include <pthread.h>
#include <stdio.h>
#include <string.h>

/* exported by hev-socks5-tunnel */
extern int tunnel_main(char **argv);
extern void tunnel_terminate(void);

static char config_path[512];
static char *argv_holder[3];
static volatile int running = 0;
static pthread_t tid;

static void *runner(void *arg) {
    (void)arg;
    tunnel_main(argv_holder);
    running = 0;
    return NULL;
}

JNIEXPORT jboolean JNICALL
Java_com_alphaplus_vpn_core_HevTunnel_nativeStart(JNIEnv *env, jclass clz,
        jint tun_fd, jstring socks_addr, jint socks_port, jint mtu, jstring cfg_path) {
    (void)clz;
    if (running) return JNI_TRUE;

    const char *addr = (*env)->GetStringUTFChars(env, socks_addr, NULL);
    const char *path = (*env)->GetStringUTFChars(env, cfg_path, NULL);
    if (!addr || !path) {
        if (addr) (*env)->ReleaseStringUTFChars(env, socks_addr, addr);
        if (path) (*env)->ReleaseStringUTFChars(env, cfg_path, path);
        return JNI_FALSE;
    }

    FILE *f = fopen(path, "w");
    if (!f) {
        (*env)->ReleaseStringUTFChars(env, socks_addr, addr);
        (*env)->ReleaseStringUTFChars(env, cfg_path, path);
        return JNI_FALSE;
    }
    fprintf(f, "tun-fd: %d\n", (int)tun_fd);
    fprintf(f, "socks5: %s\n", addr);
    fprintf(f, "socks5-port: %d\n", (int)socks_port);
    fprintf(f, "mtu: %d\n", (int)mtu);
    fprintf(f, "udp: tcp\n");
    fprintf(f, "log-level: warn\n");
    fclose(f);

    snprintf(config_path, sizeof(config_path), "%s", path);
    (*env)->ReleaseStringUTFChars(env, socks_addr, addr);
    (*env)->ReleaseStringUTFChars(env, cfg_path, path);

    argv_holder[0] = (char *)"hev-socks5-tunnel";
    argv_holder[1] = (char *)"-c";
    argv_holder[2] = config_path;

    if (pthread_create(&tid, NULL, runner, NULL) == 0) {
        running = 1;
        return JNI_TRUE;
    }
    return JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_alphaplus_vpn_core_HevTunnel_nativeStop(JNIEnv *env, jclass clz) {
    (void)env; (void)clz;
    if (running) {
        tunnel_terminate();
        running = 0;
    }
}
