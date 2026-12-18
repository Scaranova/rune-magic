// Stands in front of LWJGL's libglfw: the game's window is created but never shown, takes no focus, never waits for a
// display refresh. Everything else falls through to the real library, which this one is linked to.
#define _GNU_SOURCE
#include <dlfcn.h>
#define VISIBLE 0x00020004
#define FOCUSED 0x00020001
typedef void W;
#define REAL(name) dlsym(RTLD_NEXT, name)
W *glfwCreateWindow(int w, int h, const char *title, W *monitor, W *share) {
    void (*hint)(int, int) = REAL("glfwWindowHint");
    W *(*create)(int, int, const char *, W *, W *) = REAL("glfwCreateWindow");
    hint(VISIBLE, 0);
    hint(FOCUSED, 0);
    return create(w, h, title, 0, share);
}
void glfwShowWindow(W *w) {}
void glfwFocusWindow(W *w) {}
void glfwMaximizeWindow(W *w) {}
void glfwRestoreWindow(W *w) {}
void glfwRequestWindowAttention(W *w) {}
void glfwSetWindowMonitor(W *w, W *m, int x, int y, int a, int b, int r) {}
void glfwSwapInterval(int i) { ((void (*)(int))REAL("glfwSwapInterval"))(0); }
