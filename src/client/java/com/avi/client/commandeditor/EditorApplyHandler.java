package com.avi.client.commandeditor;

@FunctionalInterface
public interface EditorApplyHandler {
    boolean apply(String source);
}