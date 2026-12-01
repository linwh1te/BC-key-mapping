/*
 * Rootless Book Cover remapper. Run as Android's adb shell user. Grabs only the
 * specified keyboard, and passes its Linux key events through a uinput device.
 * Closing the process releases the grab and removes the virtual keyboard.
 */
#define _GNU_SOURCE
#include <errno.h>
#include <fcntl.h>
#include <limits.h>
#include <linux/input.h>
#include <linux/uinput.h>
#include <poll.h>
#include <signal.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/file.h>
#include <sys/ioctl.h>
#include <sys/prctl.h>
#include <time.h>
#include <unistd.h>
#include "mapping.h"

#define DEFAULT_NAME "Book Cover Keyboard Slim (EF-DT730)"
#define VIRTUAL_NAME "s8-keymap output"
#define LOCK_PATH "/data/local/tmp/s8-keymap.lock"

static volatile sig_atomic_t stop;
static void on_signal(int unused) { (void)unused; stop = 1; }
static int64_t now_ms(void) {
    struct timespec ts;
    clock_gettime(CLOCK_MONOTONIC, &ts);
    return (int64_t)ts.tv_sec * 1000 + ts.tv_nsec / 1000000;
}
static void nap(int ms) { poll(NULL, 0, ms); }

static int find_keyboard(const char *name) {
    char path[64], found[256];
    for (int n = 0; n < 128; n++) {
        snprintf(path, sizeof(path), "/dev/input/event%d", n);
        int fd = open(path, O_RDONLY | O_NONBLOCK | O_CLOEXEC);
        if (fd < 0) continue;
        found[0] = 0;
        if (ioctl(fd, EVIOCGNAME(sizeof(found)), found) >= 0 && strcmp(found, name) == 0) return fd;
        close(fd);
    }
    return -1;
}

static int make_virtual(int in, const struct km_config *config) {
    _Static_assert(KEY_CNT >= KM_KEY_COUNT, "evdev key bitmap is too small");
    unsigned char keys[(KEY_CNT + 7) / 8] = {0};
    struct uinput_user_dev dev = {0};
    if (ioctl(in, EVIOCGID, &dev.id) < 0 || ioctl(in, EVIOCGBIT(EV_KEY, sizeof(keys)), keys) < 0) {
        perror("read input capabilities"); return -1;
    }
    /* A target or hold modifier need not be present on the physical keyboard. */
    km_add_output_capabilities(config, keys);
    int out = open("/dev/uinput", O_RDWR | O_NONBLOCK | O_CLOEXEC);
    if (out < 0) { perror("open /dev/uinput"); return -1; }
    if (ioctl(out, UI_SET_EVBIT, EV_KEY) < 0) goto fail;
    for (int code = 0; code < KEY_CNT; code++) {
        if ((keys[code / 8] & (1u << (code % 8))) && ioctl(out, UI_SET_KEYBIT, code) < 0) goto fail;
    }
    snprintf(dev.name, sizeof(dev.name), "%s", VIRTUAL_NAME);
    if (write(out, &dev, sizeof(dev)) != sizeof(dev) || ioctl(out, UI_DEV_CREATE) < 0) goto fail;
    return out;
fail:
    perror("create uinput keyboard"); close(out); return -1;
}

static int wait_for_virtual(void) {
    int64_t deadline = now_ms() + 3000;
    while (!stop && now_ms() < deadline) {
        int fd = find_keyboard(VIRTUAL_NAME);
        if (fd >= 0) { close(fd); return 0; }
        nap(50);
    }
    fprintf(stderr, "virtual keyboard did not appear\n");
    return -1;
}

static int no_keys_down(int in) {
    unsigned char keys[(KEY_CNT + 7) / 8] = {0};
    if (ioctl(in, EVIOCGKEY(sizeof(keys)), keys) < 0) return -1;
    for (unsigned i = 0; i < sizeof(keys); i++) if (keys[i]) return 0;
    return 1;
}

struct output { int fd, failed; };
static void emit_key(void *context, int code, int value) {
    struct output *out = context;
    struct input_event events[2] = {0};
    events[0].type = EV_KEY; events[0].code = code; events[0].value = value;
    events[1].type = EV_SYN; events[1].code = SYN_REPORT;
    if (write(out->fd, events, sizeof(events)) != sizeof(events)) {
        if (!out->failed) perror("write uinput");
        out->failed = 1;
    }
}

static void run_keyboard(int in, const struct km_config *config) {
    int clock = CLOCK_MONOTONIC;
    int event_clock_ok = ioctl(in, EVIOCSCLOCKID, &clock) == 0;
    int out_fd = make_virtual(in, config);
    if (out_fd < 0) return;
    if (wait_for_virtual() < 0) goto done;
    /* Give Android's InputReader time to open the newly registered device. */
    nap(200);

    /* Never begin by stealing an already-pressed key: wait until all are up. */
    while (!stop) {
        int clear = no_keys_down(in);
        if (clear < 0) goto done;
        if (!clear) { nap(50); continue; }
        if (ioctl(in, EVIOCGRAB, 1) < 0) { perror("grab keyboard"); goto done; }
        /* Discard events queued before the grab: Android already saw them. */
        struct input_event stale[64];
        while (read(in, stale, sizeof(stale)) > 0) {}
        clear = no_keys_down(in);
        if (clear == 1) break;
        ioctl(in, EVIOCGRAB, 0);
        if (clear < 0) goto done;
    }
    if (stop) goto done;
    fprintf(stderr, "keyboard grabbed; mapping active\n");
    fflush(stderr);

    struct output out = {.fd=out_fd};
    struct keymap mapping;
    km_init_config(&mapping, config, emit_key, &out);
    while (!stop && !out.failed) {
        struct pollfd pfd = {.fd=in, .events=POLLIN};
        int result = poll(&pfd, 1, km_wait_ms(&mapping, now_ms()));
        if (result < 0) { if (errno == EINTR) continue; perror("poll input"); break; }
        if (result == 0) { km_tick(&mapping, now_ms()); continue; }
        if (pfd.revents & (POLLERR | POLLHUP | POLLNVAL)) break;
        if (!(pfd.revents & POLLIN)) continue;
        for (;;) {
            struct input_event events[64];
            ssize_t n = read(in, events, sizeof(events));
            if (n < 0 && (errno == EAGAIN || errno == EWOULDBLOCK)) break;
            if (n < 0 && errno == EINTR) continue;
            if (n <= 0 || n % sizeof(events[0])) { out.failed = 1; break; }
            for (ssize_t i = 0; i < n / (ssize_t)sizeof(events[0]); i++) {
                struct input_event *e = &events[i];
                if (e->type == EV_SYN && e->code == SYN_DROPPED) {
                    fprintf(stderr, "input overflow; reconnecting to reset state\n");
                    out.failed = 1; break;
                }
                if (e->type == EV_KEY) {
                    int64_t at = event_clock_ok ? (int64_t)e->time.tv_sec * 1000 + e->time.tv_usec / 1000 : now_ms();
                    km_key(&mapping, e->code, e->value, at);
                }
            }
            if (out.failed) break;
        }
        km_tick(&mapping, now_ms());
    }
    ioctl(in, EVIOCGRAB, 0);
    fprintf(stderr, "keyboard released\n");
done:
    ioctl(out_fd, UI_DEV_DESTROY);
    close(out_fd);
}

int main(int argc, char **argv) {
    struct km_options options;
    const char *error = NULL;
    if (km_parse_options(&options, argc, argv, &error) < 0) {
        fprintf(stderr, "invalid command line: %s\n"
                "usage: s8-keymap [--test-name INPUT_DEVICE_NAME] [--map-config CONFIG]\n", error);
        return 2;
    }
    const char *name = options.test_name ? options.test_name : DEFAULT_NAME;
    const char *lock_path = options.test_name ? "/data/local/tmp/s8-keymap-test.lock" : LOCK_PATH;
    signal(SIGINT, on_signal); signal(SIGTERM, on_signal); signal(SIGHUP, SIG_IGN);
    /* A Shizuku UserService can bind the mapper's lifetime to its own process.
       Plain adb/Magisk launches do not set this variable and retain their old behavior. */
    const char *parent_value = getenv("S8_KEYMAP_PARENT_PID");
    if (parent_value) {
        char *end = NULL;
        errno = 0;
        long parent = strtol(parent_value, &end, 10);
        if (errno || !end || *end || parent <= 1 || parent > INT_MAX) {
            fprintf(stderr, "invalid S8_KEYMAP_PARENT_PID\n"); return 1;
        }
        if (prctl(PR_SET_PDEATHSIG, SIGTERM, 0, 0, 0) < 0) {
            perror("set parent death signal"); return 1;
        }
        /* Close the race where the parent died just before prctl. */
        if (getppid() != parent || stop) {
            fprintf(stderr, "mapper parent is no longer alive\n"); return 1;
        }
    }
    int lock = open(lock_path, O_CREAT | O_RDWR | O_CLOEXEC, 0600);
    if (lock < 0 || flock(lock, LOCK_EX | LOCK_NB) < 0) {
        fprintf(stderr, "another s8-keymap instance is running, or lock unavailable\n"); return 1;
    }
    fprintf(stderr, "waiting for keyboard: %s\n", name);
    while (!stop) {
        int in = find_keyboard(name);
        if (in < 0) { nap(500); continue; }
        run_keyboard(in, &options.config);
        close(in);
        if (!stop) nap(500);
    }
    close(lock);
    return 0;
}
