#include <jni.h>
extern "C" int zz_payout(int, int);
extern "C" int zz_spin();
extern "C" JNIEXPORT jint JNICALL Java_com_zeb_zebzino_GameView_payout(JNIEnv*, jclass, jint b, jint n) { return zz_payout(b, n); }
extern "C" JNIEXPORT jint JNICALL Java_com_zeb_zebzino_GameView_spin(JNIEnv*, jclass) { return zz_spin(); }
