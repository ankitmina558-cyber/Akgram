// Akegram VoiceFx - mic chain: HPF -> NoiseSmooth -> Gain -> EQ -> Saturation -> Comp -> Trim -> MinLoudness -> Limiter
#pragma once
#include <cmath>
#include <cstdint>
#include <atomic>
namespace voicefx {
enum { ENABLED, GAIN, TRIM, SAT, COMP_TH, PRESENCE, BASS, TREBLE, LIMIT, NOISE, MIN_LOUD, N_PARAMS };
// defaults = your screenshot values (+ MIN_LOUD guard, dBFS RMS, 0 = off)
static std::atomic<float> P[N_PARAMS] = {1, 24, 4, 0.28f, -38, 8, 3, 6, -2, 3, -6.5f};
inline void setParam(int i, float v) { if (i >= 0 && i < N_PARAMS) P[i].store(v); }
static inline float db2lin(float d) { return std::pow(10.f, d / 20.f); }
struct Biquad {
  float b0=1,b1=0,b2=0,a1=0,a2=0,z1=0,z2=0; float cache=-999;
  void peak(float fs,float f,float q,float g){float A=std::pow(10.f,g/40),w=2*M_PI*f/fs,al=std::sin(w)/(2*q),c=std::cos(w);
    float a0=1+al/A;b0=(1+al*A)/a0;b1=-2*c/a0;b2=(1-al*A)/a0;a1=-2*c/a0;a2=(1-al/A)/a0;}
  void shelf(float fs,float f,float g,bool hi){float A=std::pow(10.f,g/40),w=2*M_PI*f/fs,c=std::cos(w),s=std::sin(w),be=std::sqrt(A)*s;
    float a0;if(!hi){a0=(A+1)+(A-1)*c+be;b0=A*((A+1)-(A-1)*c+be)/a0;b1=2*A*((A-1)-(A+1)*c)/a0;b2=A*((A+1)-(A-1)*c-be)/a0;a1=-2*((A-1)+(A+1)*c)/a0;a2=((A+1)+(A-1)*c-be)/a0;}
    else{a0=(A+1)-(A-1)*c+be;b0=A*((A+1)+(A-1)*c+be)/a0;b1=-2*A*((A-1)+(A+1)*c)/a0;b2=A*((A+1)+(A-1)*c-be)/a0;a1=2*((A-1)-(A+1)*c)/a0;a2=((A+1)-(A-1)*c-be)/a0;}}
  void hpf(float fs,float f){float w=2*M_PI*f/fs,al=std::sin(w)/(2*0.707f),c=std::cos(w),a0=1+al;b0=(1+c)/2/a0;b1=-(1+c)/a0;b2=b0;a1=-2*c/a0;a2=(1-al)/a0;}
  inline float run(float x){float y=b0*x+z1;z1=b1*x-a1*y+z2;z2=b2*x-a2*y;return y;}
};
struct Chain {
  float fs=48000; Biquad hp,bass,pres,treb; float last[3]={-999,-999,-999};
  float envC=0, grC=1, envN=0, gN=1, rms2=0, gFloor=1, gLim=1;
  void init(float sr){fs=sr;hp.hpf(fs,80);}
  static float coef(float ms,float fs){return std::exp(-1.f/(ms*0.001f*fs));}
  void process(int16_t* buf,int n){
    if(P[ENABLED].load()<0.5f) return;
    float gain=db2lin(P[GAIN]),trim=db2lin(P[TRIM]),sat=P[SAT],th=P[COMP_TH],ceil=db2lin(P[LIMIT]);
    float bs=P[BASS],pr=P[PRESENCE],tr=P[TREBLE],ns=P[NOISE],minL=P[MIN_LOUD];
    if(bs!=last[0]){bass.shelf(fs,120,bs,false);last[0]=bs;}
    if(pr!=last[1]){pres.peak(fs,3000,0.9f,pr);last[1]=pr;}
    if(tr!=last[2]){treb.shelf(fs,8000,tr,true);last[2]=tr;}
    static float aA,aR,nA,nR,fA,fR,lR; aA=coef(5,fs);aR=coef(80,fs);nA=coef(5,fs);nR=coef(120,fs);fA=coef(1500,fs);fR=coef(300,fs);lR=coef(60,fs);
    float ratio=4.f, gateTh=db2lin(-52), maxAtt=db2lin(-1.8f*ns);   // Smooth Noise: only touches very quiet noise
    float target=minL<0?db2lin(minL):0, rmsA=coef(400,fs);
    for(int i=0;i<n;i++){
      float x=hp.run(buf[i]/32768.f);
      float a=std::fabs(x); envN=a>envN?nA*envN+(1-nA)*a:nR*envN+(1-nR)*a;
      float gT=envN<gateTh?maxAtt:1.f; gN=0.999f*gN+0.001f*gT; x*=gN;
      x*=gain; x=bass.run(x); x=pres.run(x); x=treb.run(x);
      if(sat>0){float d=1+5*sat; x=(1-sat)*x+sat*std::tanh(d*x);}
      float lv=std::fabs(x); envC=lv>envC?aA*envC+(1-aA)*lv:aR*envC+(1-aR)*lv;
      float ed=20*std::log10(envC+1e-9f), g=1.f;
      if(ed>th){float over=ed-th; g=db2lin(-(over-over/ratio));}
      grC=g<grC?0.9f*grC+0.1f*g:0.9995f*grC+0.0005f*g; x*=grC*trim;
      // Min Loudness guard: if active speech is below target RMS, slowly raise (max +18 dB)
      rms2=rmsA*rms2+(1-rmsA)*x*x; float rms=std::sqrt(rms2);
      if(target>0 && rms>db2lin(-55)){float want=target/(rms+1e-9f); want=want<1?1:(want>8?8:want);
        gFloor=want>gFloor?fA*gFloor+(1-fA)*want:fR*gFloor+(1-fR)*want;} x*=gFloor;
      float p=std::fabs(x)/(ceil*2.f), gl=p>1?1.f/p:1.f; gLim=gl<gLim?gl:lR*gLim+(1-lR)*gl;
      x*=gLim; x=ceil*std::tanh(x/ceil*1.6f);   // soft-clip to ceiling = dense, loud, like your reference
      int v=(int)(x*32767.f); buf[i]=(int16_t)(v>32767?32767:(v<-32768?-32768:v));
    }
  }
};
}
