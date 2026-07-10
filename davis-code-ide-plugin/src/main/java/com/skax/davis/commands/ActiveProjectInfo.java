package com.skax.davis.commands;

public class ActiveProjectInfo {
    private final String name;
    private final String path;

    public ActiveProjectInfo(String name, String path) {
        this.name = name;
        this.path = path;
    }

    public String getName() {
        return name;
    }

    public String getPath() {
        return path;
    }
}
