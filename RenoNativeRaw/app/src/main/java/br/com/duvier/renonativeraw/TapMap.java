package br.com.duvier.renonativeraw;

/**
 * 0.1.9: maps a tap on the portrait preview to the sensor's active array (AF region) and to the preview
 * bitmap used by the contrast sweep. Pure Java for synthetic tests.
 */
final class TapMap {
    private TapMap(){}
    /**
     * View point (u,v) in [0,1] (u to the right, v down) to normalized sensor coordinates, for the sensor
     * orientation reported by Camera2 (degrees clockwise the sensor image must rotate to be upright).
     */
    static float[] toSensor(float u,float v,int sensorOrientation){
        u=clamp(u);v=clamp(v);
        switch(((sensorOrientation%360)+360)%360){
            case 90: return new float[]{v,1-u};
            case 180: return new float[]{1-u,1-v};
            case 270: return new float[]{1-v,u};
            default: return new float[]{u,v};
        }
    }
    /** AF rectangle {left,top,right,bottom} in active-array pixels, size = fraction of the shorter side, kept inside. */
    static int[] region(float sx,float sy,int arrayW,int arrayH,float fraction){
        int side=Math.max(2,Math.round(Math.min(arrayW,arrayH)*fraction));
        int cx=Math.round(clamp(sx)*arrayW),cy=Math.round(clamp(sy)*arrayH);
        int l=Math.max(0,Math.min(arrayW-side,cx-side/2)),t=Math.max(0,Math.min(arrayH-side,cy-side/2));
        return new int[]{l,t,l+side,t+side};
    }
    /** Contrast ROI {x0,y0,x1,y1} in a w x h preview bitmap around (u,v); half-size = w/4 x h/4 like the center ROI. */
    static int[] roi(float u,float v,int w,int h){
        int rw=w/4,rh=h/4;
        int cx=Math.round(clamp(u)*w),cy=Math.round(clamp(v)*h);
        int x0=Math.max(0,Math.min(w-2*rw,cx-rw)),y0=Math.max(0,Math.min(h-2*rh,cy-rh));
        return new int[]{x0,y0,x0+2*rw,y0+2*rh};
    }
    static float clamp(float x){return Float.isFinite(x)?Math.max(0,Math.min(1,x)):.5f;}
}
