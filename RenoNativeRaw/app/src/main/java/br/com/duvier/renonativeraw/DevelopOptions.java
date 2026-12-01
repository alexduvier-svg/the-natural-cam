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
    String log="";
    DevelopOptions(String name,String suffix,boolean shading,boolean clip,boolean curve){this.name=name;this.suffix=suffix;this.shading=shading;this.clip=clip;this.curve=curve;}
    static DevelopOptions complete(){return new DevelopOptions("0.1.10","_NATURAL",true,true,true);}
    static List<DevelopOptions> plan(boolean compare){
        List<DevelopOptions> l=new ArrayList<>();
        if(compare){
            l.add(new DevelopOptions("A_0.1.9","_NAT_A_0.1.9",false,false,false));
            l.add(new DevelopOptions("B_sombra","_NAT_B_sombra",true,false,false));
            l.add(new DevelopOptions("C_sombra_realce","_NAT_C_sombra_realce",true,true,false));
        }
        l.add(complete());
        return l;
    }
}
