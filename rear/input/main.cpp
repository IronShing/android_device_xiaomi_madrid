/*
 * Copyright (C) 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

// One request a connection, one line:
//   "list"                       -> the output of `getevent -pl`
//   "read /dev/input/eventN"     -> the output of `getevent /dev/input/eventN`, until hung up
// Nothing else is run, and no other path is opened.

#define LOG_TAG "madrid_rear_input"

#include <android-base/logging.h>
#include <cutils/sockets.h>

#include <poll.h>
#include <signal.h>
#include <string.h>
#include <sys/socket.h>
#include <sys/wait.h>
#include <unistd.h>

#include <string>

static const char kGetevent[] = "/system/bin/getevent";

static bool validDevice(const std::string& path) {
    static const std::string prefix = "/dev/input/event";
    if (path.compare(0, prefix.size(), prefix) != 0) return false;
    const std::string n = path.substr(prefix.size());
    if (n.empty() || n.size() > 3) return false;
    for (char c : n) if (c < '0' || c > '9') return false;
    return true;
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
    const std::string request = readLine(fd);
    const bool list = request == "list";
    std::string device;
    if (!list) {
        if (request.compare(0, 5, "read ") != 0) _exit(2);
        device = request.substr(5);
        if (!validDevice(device)) _exit(2);
    }
    const pid_t tool = fork();
    if (tool < 0) _exit(3);
    if (tool == 0) {
        dup2(fd, STDOUT_FILENO);
        dup2(fd, STDERR_FILENO);
        close(fd);
        if (list) execl(kGetevent, "getevent", "-pl", (char*)nullptr);
        else execl(kGetevent, "getevent", device.c_str(), (char*)nullptr);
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
