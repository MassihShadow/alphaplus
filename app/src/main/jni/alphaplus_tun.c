/* Alpha+ JNI wrapper around hev-socks5-tunnel.
 * Starts the tunnel on an already-created TUN file descriptor (from
 * VpnService.establish()) and forwards traffic to a local SOCKS5 proxy.
 *
 * Uses the current library API of hev-socks5-tunnel:
 *   int  hev_socks5_tunnel_main_from_str(const unsigned char *cfg, unsigned int len, int tun_fd);
 *   void hev_socks5_tunnel_quit(void);
 * The YAML uses the nested format (tunnel:/socks5:/misc:) and enables the
 * SOCKS5 UDP-ASSOCIATE relay ("udp: 'udp'") so DNS and other UDP traffic
 * survive the tunnel (Xray / sing-box local inbounds both support it).
 */
#include <jni.h>
#include <pthread.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

/* exported by hev-socks5-tunnel when built with -DENABLE_LIBRARY */
extern int hev_socks5_tunnel_main_from_str(const unsigned char *config_str,
        unsigned int config_len, int tun_fd);
extern void hev_socks5_tunnel_quit(void);

struct start_args {
    char *yaml;
    int tun_fd;
};

static volatile int running = 0;
static pthread_t tid;

static void *runner(void *arg) {
    struct start_args *a = (struct start_args *)arg;
    hev_socks5_tunnel_main_from_str((const unsigned char *)a->yaml,
            (unsigned int)strlen(a->yaml), a->tun_fd);
    free(a->yaml);
    free(a);
    running = 0;
    return NULL;
}

JNIEXPORT jboolean JNICALL
Java_com_alphaplus_vpn_core_HevTunnel_nativeStart(JNIEnv *env, jclass clz,
        jint tun_fd, jstring socks_addr, jint socks_port, jint mtu, jstring log_path) {
    (void)clz;
    if (running) return JNI_TRUE;

    const char *addr = (*env)->GetStringUTFChars(env, socks_addr, NULL);
    const char *logf = log_path ? (*env)->GetStringUTFChars(env, log_path, NULL) : NULL;
    if (!addr) {
        if (logf) (*env)->ReleaseStringUTFChars(env, log_path, logf);
        return JNI_FALSE;
    }

    struct start_args *a = (struct start_args *)malloc(sizeof(struct start_args));
    if (!a) {
        (*env)->ReleaseStringUTFChars(env, socks_addr, addr);
        if (logf) (*env)->ReleaseStringUTFChars(env, log_path, logf);
        return JNI_FALSE;
    }

    size_t cap = strlen(addr) + (logf ? strlen(logf) : 0) + 512;
    a->yaml = (char *)calloc(1, cap);
    if (!a->yaml) {
        free(a);
        (*env)->ReleaseStringUTFChars(env, socks_addr, addr);
        if (logf) (*env)->ReleaseStringUTFChars(env, log_path, logf);
        return JNI_FALSE;
    }

    if (logf && logf[0] != '\0') {
        snprintf(a->yaml, cap,
            "tunnel:\n"
            "  name: alphaplus\n"
            "  mtu: %d\n"
            "  ipv4: 26.26.26.1\n"
            "  ipv6: 'fdfe:dcba:9876::1'\n"
            "socks5:\n"
            "  address: %s\n"
            "  port: %d\n"
            "  udp: 'udp'\n"
            "misc:\n"
            "  log-level: warn\n"
            "  log-file: '%s'\n",
            (int)mtu, addr, (int)socks_port, logf);
    } else {
        snprintf(a->yaml, cap,
            "tunnel:\n"
            "  name: alphaplus\n"
            "  mtu: %d\n"
            "  ipv4: 26.26.26.1\n"
            "  ipv6: 'fdfe:dcba:9876::1'\n"
            "socks5:\n"
            "  address: %s\n"
            "  port: %d\n"
            "  udp: 'udp'\n"
            "misc:\n"
            "  log-level: warn\n",
            (int)mtu, addr, (int)socks_port);
    }

    a->tun_fd = (int)tun_fd;

    (*env)->ReleaseStringUTFChars(env, socks_addr, addr);
    if (logf) (*env)->ReleaseStringUTFChars(env, log_path, logf);

    if (pthread_create(&tid, NULL, runner, a) == 0) {
        running = 1;
        return JNI_TRUE;
    }
    free(a->yaml);
    free(a);
    return JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_alphaplus_vpn_core_HevTunnel_nativeStop(JNIEnv *env, jclass clz) {
    (void)env; (void)clz;
    if (running) {
        hev_socks5_tunnel_quit();
        running = 0;
    }
}
