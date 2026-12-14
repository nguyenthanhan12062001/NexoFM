package com.nexo.filemanager.fileaccess;

interface IArchiveIsolationService {
    int listEntriesToFile(String archivePath, String password, String charsetName, String outJsonPath);
    String extractSingleEntry(String archivePath, String entryPath, String password, String charsetName);
}
