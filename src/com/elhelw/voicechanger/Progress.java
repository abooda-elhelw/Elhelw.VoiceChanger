package com.elhelw.voicechanger;

/** Progress callback handed to the conversion engine. */
public interface Progress {
    void on(String stage, float p);
}
