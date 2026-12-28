/*
 * Copyright (C) 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

// One request a connection, the line "read": the output of `getevent` on the rear touch panel,
// until the client hangs up. The panel is found here, by its name; the client names nothing,
// and no other input device is ever opened for it.

#define LOG_TAG "madrid_rear_input"

#include <android-base/logging.h>
#include <cutils/sockets.h>

#include <dirent.h>
#include <fcntl.h>
#include <linux/input.h>
#include <poll.h>
#include <signal.h>
#include <string.h>
#include <sys/ioctl.h>
#include <sys/socket.h>
#include <sys/wait.h>
#include <unistd.h>

#include <string>

static const char kGetevent[] = "/system/bin/getevent";

// The rear panel's touch device. Event numbers move between boots; the name does not.
static const char kRearTouchName[] = "Xiaomi_Touch_Input_1";

static std::string findRearTouch() {
    DIR* dir = opendir("/dev/input");
    if (dir == nullptr) return "";
    std::string found;
    while (struct dirent* e = readdir(dir)) {
        if (strncmp(e->d_name, "event", 5) != 0) continue;
        const std::string path = std::string("/dev/input/") + e->d_name;
        const int fd = open(path.c_str(), O_RDONLY | O_CLOEXEC | O_NONBLOCK);
        if (fd < 0) continue;
        char name[80] = {};
        const bool ok = ioctl(fd, EVIOCGNAME(sizeof(name) - 1), name) >= 0;
        close(fd);
        if (ok && strcmp(name, kRearTouchName) == 0) {
            found = path;
            break;
        }
    }
    closedir(dir);
    return found;
}

static std::string readLine(int fd) {
    std::string line;
    char c;
    struct pollfd p = {fd, POLLIN, 0};
    while (line.size() < 64) {
        if (poll(&p, 1, 2000) <= 0) return "";
        if (read(fd, &c, 1) != 1) return "";
        if (c == '\n') return line;
        line.push_back(c);
    }
    return "";
}

// Runs in the child of one connection.
static void serve(int fd) {
    if (readLine(fd) != "read") _exit(2);
    const std::string device = findRearTouch();
    if (device.empty()) _exit(4);
    const pid_t tool = fork();
    if (tool < 0) _exit(3);
    if (tool == 0) {
        dup2(fd, STDOUT_FILENO);
        dup2(fd, STDERR_FILENO);
        close(fd);
        execl(kGetevent, "getevent", device.c_str(), (char*)nullptr);
        _exit(127);
    }
    // getevent blocks in poll() on the device and would not notice the client going while no
    // finger is down: the hang-up is watched here, and the tool ended with it.
    struct pollfd p = {fd, POLLRDHUP, 0};
    for (;;) {
        int status;
        if (waitpid(tool, &status, WNOHANG) == tool) break;
        if (poll(&p, 1, 1000) > 0 && (p.revents & (POLLRDHUP | POLLHUP | POLLERR))) {
            kill(tool, SIGKILL);
            waitpid(tool, &status, 0);
            break;
        }
    }
    _exit(0);
}

int main() {
    signal(SIGPIPE, SIG_IGN);
    // Children are reaped by the kernel.
    signal(SIGCHLD, SIG_IGN);
    const int server = android_get_control_socket("rear_input");
    if (server < 0) {
        PLOG(ERROR) << "no control socket";
        return 1;
    }
    if (listen(server, 4) < 0) {
        PLOG(ERROR) << "listen";
        return 1;
    }
    for (;;) {
        const int fd = accept4(server, nullptr, nullptr, SOCK_CLOEXEC);
        if (fd < 0) {
            if (errno == EINTR) continue;
            PLOG(ERROR) << "accept";
            return 1;
        }
        const pid_t child = fork();
        if (child == 0) {
            close(server);
            // Its own children are waited for: the default again.
            signal(SIGCHLD, SIG_DFL);
            serve(fd);
        }
        close(fd);
    }
}
