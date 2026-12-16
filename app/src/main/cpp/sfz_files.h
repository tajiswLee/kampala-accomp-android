#pragma once
// path("/sfzfd/…", ".." 없이)를 열면 이 파일 번호를 읽게 함. 번호는 앱이 끝날 때까지 닫지 않아야 함
void sfz_files_add(const char *path, int fd);
