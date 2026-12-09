package com.nexo.filemanager.fileaccess;

interface IShizukuFileService {
    void destroy();
    int getUid();
    String listDirectoryEncoded(String path, boolean includeHidden);
    boolean exists(String path);
    boolean isDirectory(String path);
    boolean mkdirs(String path);
    boolean renamePath(String srcPath, String destPath);
    boolean deletePath(String path);
    boolean copyPath(String srcPath, String destPath);
    byte[] readHead(String path, int maxBytes);
}
