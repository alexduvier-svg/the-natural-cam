package br.com.duvier.renonativeraw;
public class FocusPlanTest {
 public static void main(String[] args){
  float[] wide=FocusPlan.positions(2.5f,.888f,true,false);
  if(wide[0]!=0||wide[wide.length-1]!=2.5f)throw new AssertionError("wide bounds");
  float[] near=FocusPlan.positions(2.5f,0,false,false);
  if(near[0]!=0||near[near.length-1]>.11f)throw new AssertionError("fine bounds");
  if(FocusPlan.best(new float[]{0,1,2},new double[]{.1,.4,.2},0)!=1)throw new AssertionError("best");
  if(FocusPlan.best(new float[]{0,1,2},new double[]{.1,.104,.1},0)!=0)throw new AssertionError("retain");
  if(FocusPlan.best(new float[]{0,1},new double[]{Double.NaN,0},0)!=-1)throw new AssertionError("reject");
  if(!FocusPlan.ambiguous(new double[]{1,1.01,1.02},2))throw new AssertionError("flat");
  if(FocusPlan.ambiguous(new double[]{.1,.4,.2},1))throw new AssertionError("peak");
  int[] flat=new int[64*64];java.util.Arrays.fill(flat,0xff606060);
  if(PhotoMath.focusScoreAdaptive(flat,64,64,12800)!=0)throw new AssertionError("night flat");
  System.out.println("8 adaptive focus checks passed");
 }
}
