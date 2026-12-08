#include <jni.h>
#include "voicefx.h"
static voicefx::Chain chain;
extern "C" {
JNIEXPORT void JNICALL Java_org_akegram_VoiceFx_setParam(JNIEnv*, jclass, jint i, jfloat v){ voicefx::setParam(i,v); }
JNIEXPORT void JNICALL Java_org_akegram_VoiceFx_init(JNIEnv*, jclass, jint sr){ chain.init((float)sr); }
// Easiest hook: pass the DirectByteBuffer that holds the mic PCM (16-bit little-endian) right after AudioRecord.read()
JNIEXPORT void JNICALL Java_org_akegram_VoiceFx_processBuffer(JNIEnv* env, jclass, jobject buf, jint bytes){
  int16_t* pcm=(int16_t*)env->GetDirectBufferAddress(buf); if(pcm) chain.process(pcm, bytes/2); }
}
// Call this from the tgcalls/WebRTC capture path, right before the frame is encoded:
extern "C" void akegram_process(int16_t* pcm, int n){ chain.process(pcm,n); }
