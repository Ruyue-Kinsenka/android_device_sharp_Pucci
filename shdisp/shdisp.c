#include <stdio.h>
#include <stdlib.h>
#include <fcntl.h>
#include <unistd.h>
#include <sys/ioctl.h>
#include <errno.h>

#define DRM_IOCTL_BASE			'd'
#define DRM_IOWR(nr,type) _IOWR(DRM_IOCTL_BASE,nr,type)
#define DRM_COMMAND_BASE      0x40
#define DRM_CHANGE_BASE_FPS_LOW 0x57
#define DRM_IOCTL_CHANGE_BASE_FPS_LOW DRM_IOWR((DRM_COMMAND_BASE + \
			DRM_CHANGE_BASE_FPS_LOW), int)

int main(int argc, char *argv[]) {
    if (argc != 2) {
        fprintf(stderr, "Usage: %s <fps>\n", argv[0]);
        return -1;
    }

    int fps = atoi(argv[1]);
    if (fps != 30 && fps != 60 && fps != 100 && fps != 120) {
        fprintf(stderr, "Unsupported FPS value. Supported: 30, 60, 100, 120\n");
        return -1;
    }

    int fd = open("/dev/dri/card0", O_RDWR);
    if (fd < 0) {
        perror("Failed to open /dev/dri/card0");
        return -1;
    }

    if (ioctl(fd, DRM_IOCTL_CHANGE_BASE_FPS_LOW, &fps) < 0) { 
        perror("ioctl failed");
        close(fd);
        return -1;
    }

    printf("Successfully set FPS to %d\n", fps);
    close(fd);
    return 0;
}
