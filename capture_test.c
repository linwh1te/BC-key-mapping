/* Test only: exclusively capture the remapper output so test keystrokes cannot reach apps. */
#define _GNU_SOURCE
#include <errno.h>
#include <fcntl.h>
#include <linux/input.h>
#include <poll.h>
#include <stdio.h>
#include <string.h>
#include <sys/ioctl.h>
#include <unistd.h>
int main(void) {
    int fd = -1;
    for (int tries = 0; tries < 200 && fd < 0; tries++) {
        for (int n = 0; n < 128; n++) {
            char path[64], name[256] = {0};
            snprintf(path, sizeof(path), "/dev/input/event%d", n);
            int f = open(path, O_RDONLY | O_NONBLOCK);
            if (f < 0) continue;
            if (ioctl(f, EVIOCGNAME(sizeof(name)), name) >= 0 && !strcmp(name, "s8-keymap output")) { fd = f; break; }
            close(f);
        }
        if (fd < 0) poll(NULL, 0, 50);
    }
    if (fd < 0 || ioctl(fd, EVIOCGRAB, 1) < 0) { perror("capture grab"); return 1; }
    puts("READY"); fflush(stdout);
    for (;;) {
        struct pollfd p = {.fd=fd, .events=POLLIN};
        int r = poll(&p, 1, 10000);
        if (r <= 0 || p.revents & (POLLERR | POLLHUP | POLLNVAL)) break;
        struct input_event events[64];
        ssize_t n = read(fd, events, sizeof(events));
        if (n < 0 && (errno == EINTR || errno == EAGAIN)) continue;
        if (n <= 0) break;
        for (ssize_t i = 0; i < n / (ssize_t)sizeof(events[0]); i++)
            if (events[i].type == EV_KEY) printf("%u:%d\n", events[i].code, events[i].value);
        fflush(stdout);
    }
    ioctl(fd, EVIOCGRAB, 0); close(fd);
    return 0;
}
