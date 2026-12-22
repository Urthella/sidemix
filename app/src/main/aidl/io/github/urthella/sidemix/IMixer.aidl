package io.github.urthella.sidemix;

interface IMixer {
    /** Everything is put back when this binder dies. */
    void attach(IBinder app) = 1;
    void setOutput(int output) = 2;
    void setAppOutput(int uid, int output) = 3;
    void setVolume(int uid, int percent) = 4;
    Bundle state() = 5;
    /** Shizuku calls this number to stop the service. */
    void destroy() = 16777114;
}
