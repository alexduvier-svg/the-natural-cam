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
    final int nr,sharpen;
    // 0.1.12: "Cor OPPO" = chroma x1.10, black point 0.05 and contrast 0.25 (calibrated on the OPPO JPEG, 01/12).
    final boolean vivid;
    String log="";
    DevelopOptions(String name,String suffix,boolean shading,boolean clip,boolean curve){this(name,suffix,shading,clip,curve,Finish.NR_OFF,Finish.SHARP_OFF,false);}
    DevelopOptions(String name,String suffix,boolean shading,boolean clip,boolean curve,int nr,int sharpen,boolean vivid){this.name=name;this.suffix=suffix;this.shading=shading;this.clip=clip;this.curve=curve;this.nr=nr;this.sharpen=sharpen;this.vivid=vivid;}
    static DevelopOptions complete(int nr,int sharpen,boolean vivid){return new DevelopOptions("0.1.12","_NATURAL",true,true,true,nr,sharpen,vivid);}
    /** Compare: A = 0.1.9 development, B = 0.1.10 development without finishing, then the chosen NATURAL. */
    static List<DevelopOptions> plan(boolean compare,int nr,int sharpen,boolean vivid){
        List<DevelopOptions> l=new ArrayList<>();
        if(compare){
            l.add(new DevelopOptions("A_0.1.9","_NAT_A_0.1.9",false,false,false));
            l.add(new DevelopOptions("B_0.1.10_sem_acabamento","_NAT_B_sem_acabamento",true,true,true));
        }
        l.add(complete(nr,sharpen,vivid));
        return l;
    }
}
