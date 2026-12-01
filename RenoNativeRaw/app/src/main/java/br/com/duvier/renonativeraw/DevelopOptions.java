package br.com.duvier.renonativeraw;

import java.util.ArrayList;
import java.util.List;

/**
 * 0.1.10: which NATURAL development steps are on. "Comparar" writes the steps cumulatively from the same
 * fusion (0.1.9 -> +shading -> +highlights -> complete), so each step's effect is visible on its own.
 */
final class DevelopOptions {
    final String name,suffix;
    final boolean shading,clip,curve;
    // 0.1.11: JPEG-only finishing (Finish.NR_* and sharpening). The DNG never gets these.
    final int nr;final boolean sharpen;
    String log="";
    DevelopOptions(String name,String suffix,boolean shading,boolean clip,boolean curve){this(name,suffix,shading,clip,curve,Finish.NR_OFF,false);}
    DevelopOptions(String name,String suffix,boolean shading,boolean clip,boolean curve,int nr,boolean sharpen){this.name=name;this.suffix=suffix;this.shading=shading;this.clip=clip;this.curve=curve;this.nr=nr;this.sharpen=sharpen;}
    static DevelopOptions complete(int nr,boolean sharpen){return new DevelopOptions("0.1.11","_NATURAL",true,true,true,nr,sharpen);}
    /** Compare: A = 0.1.9 development, B = 0.1.10 development without finishing, then the chosen NATURAL. */
    static List<DevelopOptions> plan(boolean compare,int nr,boolean sharpen){
        List<DevelopOptions> l=new ArrayList<>();
        if(compare){
            l.add(new DevelopOptions("A_0.1.9","_NAT_A_0.1.9",false,false,false));
            l.add(new DevelopOptions("B_0.1.10_sem_acabamento","_NAT_B_sem_acabamento",true,true,true));
        }
        l.add(complete(nr,sharpen));
        return l;
    }
}
