package br.com.duvier.renonativeraw;
public class FusionMathTest {
 public static void main(String[] args){
  eq(FusionMath.interpolate(10,20,30,40,128,128),25);
  eq(FusionMath.interpolate(65535,65535,65535,65535,128,128),65535);
  eq(FusionMath.interpolate(3,20,30,40,0,0),3);
  eq(FusionMath.interpolate(0,100,0,100,64,0),25);
  if(Math.abs(FusionMath.parabola(4,1,2)-.5)>1e-6)throw new AssertionError("parabola");
  if(FusionMath.parabola(1,2,1)!=0)throw new AssertionError("unstable");
  if(FusionMath.threshold(200,4095,.01,.00001)<FusionMath.threshold(200,4095,0,0))throw new AssertionError("noise");
  System.out.println("7 synthetic arithmetic checks passed");
 }
 static void eq(int a,int b){if(a!=b)throw new AssertionError(a+" != "+b);}
}
