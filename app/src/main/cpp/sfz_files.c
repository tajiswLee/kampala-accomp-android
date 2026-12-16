// 고른 폴더(안드로이드 폴더 선택)의 파일은 경로로 열 수 없고 앱이 연 파일 번호로만 읽을 수 있다.
// sfz 음원은 샘플이 수백 개라, 앱이 "/sfzfd/…" 가짜 경로와 파일 번호를 짝지어 두고(sfz_files_add)
// sfizz가 부르는 fopen·stat·lstat을 링크 때 바꿔 끼워(CMakeLists의 --wrap) 그 번호로 읽게 한다. 다른 경로는 원래 함수로.
// 위치 지정 읽기(pread)라 같은 샘플을 동시에 여러 번 열어도 섞이지 않는다
#define _GNU_SOURCE // funopen64
#include "sfz_files.h"
#include <errno.h>
#include <pthread.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/stat.h>
#include <unistd.h>

#define PREFIX "/sfzfd/"
typedef struct { char *path; int fd; } Entry;
static Entry *table;
static int count, cap;
static pthread_rwlock_t lock = PTHREAD_RWLOCK_INITIALIZER;

void sfz_files_add(const char *path, int fd) {
    pthread_rwlock_wrlock(&lock);
    if (count == cap) { cap = cap ? cap * 2 : 1024; table = realloc(table, cap * sizeof *table); }
    table[count++] = (Entry){strdup(path), fd};
    pthread_rwlock_unlock(&lock);
}

// 가짜 경로면 파일 번호(없는 파일 -1), 아니면 -2
static int find(const char *path) {
    if (!path || strncmp(path, PREFIX, sizeof PREFIX - 1) != 0) return -2;
    char p[1024];
    if (strlen(path) >= sizeof p) return -1;
    strcpy(p, path);
    char *up; // "a/b/../c" → "a/c"
    while ((up = strstr(p, "/../"))) {
        char *from = up;
        while (from > p && from[-1] != '/') from--;
        memmove(from, up + 4, strlen(up + 4) + 1);
    }
    int fd = -1;
    pthread_rwlock_rdlock(&lock);
    for (int i = count - 1; i >= 0; i--) if (strcmp(table[i].path, p) == 0) { fd = table[i].fd; break; }
    pthread_rwlock_unlock(&lock);
    return fd;
}

typedef struct { int fd; off64_t pos, size; } Cookie;

static int c_read(void *h, char *buf, int n) {
    Cookie *c = h;
    ssize_t r;
    do r = pread64(c->fd, buf, (size_t)n, c->pos); while (r < 0 && errno == EINTR);
    if (r > 0) c->pos += r;
    return (int)r;
}

static fpos64_t c_seek(void *h, fpos64_t off, int whence) {
    Cookie *c = h;
    off64_t to = whence == SEEK_SET ? off : whence == SEEK_CUR ? c->pos + off : c->size + off;
    if (to < 0) { errno = EINVAL; return -1; }
    return c->pos = to;
}

static int c_close(void *h) { free(h); return 0; } // 번호는 앱이 가지고 있으므로 닫지 않음

FILE *__real_fopen(const char *path, const char *mode);
FILE *__wrap_fopen(const char *path, const char *mode) {
    int fd = find(path);
    if (fd == -2) return __real_fopen(path, mode);
    struct stat st;
    if (fd < 0 || fstat(fd, &st) != 0) { errno = ENOENT; return NULL; }
    Cookie *c = malloc(sizeof *c);
    *c = (Cookie){fd, 0, st.st_size};
    FILE *f = funopen64(c, c_read, NULL, c_seek, c_close);
    if (!f) { free(c); return NULL; }
    setvbuf(f, NULL, _IOFBF, 1 << 16); // 기본 1KB는 너무 잘게 읽음
    return f;
}

int __real_stat(const char *path, struct stat *st);
int __real_lstat(const char *path, struct stat *st);
static int fd_stat(int fd, struct stat *st) {
    if (fd < 0) { errno = ENOENT; return -1; }
    return fstat(fd, st);
}
int __wrap_stat(const char *path, struct stat *st) { int fd = find(path); return fd == -2 ? __real_stat(path, st) : fd_stat(fd, st); }
int __wrap_lstat(const char *path, struct stat *st) { int fd = find(path); return fd == -2 ? __real_lstat(path, st) : fd_stat(fd, st); }
