#include <jni.h>
#include <stdint.h>
#include <stdlib.h>
#include <string.h>
#include "tinyasr.h"
typedef struct { tinyasr_models *m; tinyasr_session *s; } Handle;
static void fail(JNIEnv *e,const char *msg){ jclass c=(*e)->FindClass(e,"java/lang/IllegalStateException"); if(c) (*e)->ThrowNew(e,c,msg); }
static jbyteArray bytes(JNIEnv *e,const char *p){if(!p)p="[]";size_t n=strlen(p);if(n>2147483647)return NULL;jbyteArray a=(*e)->NewByteArray(e,(jsize)n);if(a)(*e)->SetByteArrayRegion(e,a,0,(jsize)n,(const jbyte*)p);return a;}
JNIEXPORT jlong JNICALL Java_ie_dory_pocket_TinyAsr_open(JNIEnv *e,jclass c,jstring asr,jstring vad){
 char err[512]={0}; const char *a=(*e)->GetStringUTFChars(e,asr,NULL);if(!a)return 0;
 const char *v=(*e)->GetStringUTFChars(e,vad,NULL);if(!v){(*e)->ReleaseStringUTFChars(e,asr,a);return 0;}
 tinyasr_models *m=tinyasr_load_file(a,v,err,sizeof err);
 (*e)->ReleaseStringUTFChars(e,asr,a);(*e)->ReleaseStringUTFChars(e,vad,v);
 if(!m){fail(e,"TinyASR model load failed");return 0;}
 tinyasr_set_threads(m,2);
 tinyasr_session *s=tinyasr_session_new(m,"en",NULL,4,0,err,sizeof err);
 if(!s){tinyasr_free(m);fail(e,"TinyASR session initialization failed");return 0;}
 Handle *h=calloc(1,sizeof *h);if(!h){tinyasr_session_free(s);tinyasr_free(m);fail(e,"TinyASR allocation failed");return 0;}h->m=m;h->s=s;return (jlong)(intptr_t)h;
}
JNIEXPORT jbyteArray JNICALL Java_ie_dory_pocket_TinyAsr_push(JNIEnv *e,jclass c,jlong ptr,jshortArray pcm,jint n){
 Handle *h=(Handle*)(intptr_t)ptr;if(!h||n<0||n>3200||n>(*e)->GetArrayLength(e,pcm)){fail(e,"Invalid audio chunk");return NULL;}
 jshort samples[3200];float data[3200];(*e)->GetShortArrayRegion(e,pcm,0,n,samples);if((*e)->ExceptionCheck(e))return NULL;
 for(int i=0;i<n;i++)data[i]=samples[i]/32768.0f;
 return bytes(e,tinyasr_session_push(h->s,data,(size_t)n));
}
JNIEXPORT jbyteArray JNICALL Java_ie_dory_pocket_TinyAsr_finish(JNIEnv *e,jclass c,jlong ptr){Handle*h=(Handle*)(intptr_t)ptr;return bytes(e,h?tinyasr_session_finish(h->s):NULL);}
JNIEXPORT void JNICALL Java_ie_dory_pocket_TinyAsr_release(JNIEnv *e,jclass c,jlong ptr){Handle*h=(Handle*)(intptr_t)ptr;if(h){tinyasr_session_free(h->s);tinyasr_free(h->m);free(h);}}
