package kr.glassai.app;
import java.util.Arrays;
public class PhotoPixelsTest {
    static void must(boolean b,String name){if(!b) throw new AssertionError(name);System.out.println("PASS "+name);}
    static int[] digits(String value){
        java.awt.image.BufferedImage image=new java.awt.image.BufferedImage(1000,600,java.awt.image.BufferedImage.TYPE_INT_RGB);
        java.awt.Graphics2D g=image.createGraphics();
        g.setColor(java.awt.Color.WHITE);g.fillRect(0,0,1000,600);
        g.setColor(java.awt.Color.BLACK);g.setFont(new java.awt.Font("SansSerif",java.awt.Font.BOLD,320));
        g.drawString(value,100,400);g.dispose();
        java.awt.image.BufferedImage small=new java.awt.image.BufferedImage(PhotoPixels.N,PhotoPixels.N,java.awt.image.BufferedImage.TYPE_INT_RGB);
        g=small.createGraphics();g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION,java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(image,0,0,PhotoPixels.N,PhotoPixels.N,null);g.dispose();
        return small.getRGB(0,0,PhotoPixels.N,PhotoPixels.N,null,0,PhotoPixels.N);
    }
    public static void main(String[] args){
        int n=PhotoPixels.N;int[] a=new int[n*n];Arrays.fill(a,0xffffffff);
        for(int y=5;y<43;y++)for(int x=5;x<43;x++)if((x/4+y/4)%2==0)a[y*n+x]=0xff151515;
        must(PhotoPixels.same(a,a.clone()),"same detailed thumbnail");
        int[] shifted=a.clone();for(int y=18;y<22;y++)for(int x=18;x<22;x++)shifted[y*n+x]^=0x00ffffff;
        must(!PhotoPixels.same(a,shifted),"localized changed digit/detail");
        int[] blank=new int[n*n];Arrays.fill(blank,0xffffffff);
        must(!PhotoPixels.same(blank,blank.clone()),"blank rejected");
        must(!PhotoPixels.same(a,blank),"unrelated image rejected");
        must(!PhotoPixels.same(a,new int[1]),"invalid dimensions");
        int[] few=a.clone();for(int i=0;i<few.length;i++)few[i]=a[i]^0x00020202;
        must(PhotoPixels.same(a,few),"small resampling tolerance");
        int[] code=digits("1234");
        must(PhotoPixels.same(code,code.clone()),"synthetic four-digit exact");
        must(!PhotoPixels.same(code,digits("1235")),"different last digit");
        must(!PhotoPixels.same(code,digits("1284")),"different near-similar digit");
    }
}
