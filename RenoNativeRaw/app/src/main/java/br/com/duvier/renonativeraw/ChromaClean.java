package br.com.duvier.renonativeraw;
import android.graphics.Bitmap;
/** Three-row streaming chroma filter; no luma blur and no RAW modification. */
final class ChromaClean {
    static void apply(Bitmap bm){
        int w=bm.getWidth(),h=bm.getHeight();if(w<3||h<3)return;
        int[] up=new int[w],mid=new int[w],down=new int[w],out=new int[w];
        bm.getPixels(up,0,w,0,0,w,1);System.arraycopy(up,0,mid,0,w);bm.getPixels(down,0,w,0,1,w,1);
        for(int y=0;y<h;y++){
            for(int x=0;x<w;x++)out[x]=PhotoMath.clean(mid[x],mid[Math.max(0,x-1)],mid[Math.min(w-1,x+1)],up[x],down[x]);
            bm.setPixels(out,0,w,0,y,w,1);
            if(y+1<h){int[] temp=up;up=mid;mid=down;down=temp;if(y+2<h)bm.getPixels(down,0,w,0,y+2,w,1);else System.arraycopy(mid,0,down,0,w);}
        }
    }
}
