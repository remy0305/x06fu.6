package com.swishai.mobile;

/** Maps normalized camera coordinates to a FIBA floor using the four corners of the paint. */
public final class CourtCalibration {
    public record Point(double x,double y) {}
    private final double[] h;
    public CourtCalibration(double[] corners){
        if(corners.length!=8)throw new IllegalArgumentException("請標出禁區四個角");
        double area=0,sign=0;
        for(int i=0;i<4;i++){
            int a=2*i,b=2*((i+1)%4),c=2*((i+2)%4);
            double x=corners[a],y=corners[a+1];
            if(!Double.isFinite(x)||!Double.isFinite(y)||x<0||x>1||y<0||y>1)throw new IllegalArgumentException("校正點必須在相機畫面內");
            double cross=(corners[b]-x)*(corners[c+1]-corners[b+1])-(corners[b+1]-y)*(corners[c]-corners[b]);
            if(Math.abs(cross)<.0001||(sign!=0&&cross*sign<=0))throw new IllegalArgumentException("四點不可重疊、交叉或排成直線，請依指定順序點選");
            sign=cross;area+=x*corners[b+1]-y*corners[b];
        }
        if(Math.abs(area)<.04)throw new IllegalArgumentException("禁區在畫面中太小，請調整拍攝位置後重新校正");
        double[] floor={-2.45,0,2.45,0,2.45,5.8,-2.45,5.8};double[][] m=new double[8][9];
        for(int i=0;i<4;i++){
            double x=corners[2*i],y=corners[2*i+1],u=floor[2*i],v=floor[2*i+1];int r=2*i;
            m[r]=new double[]{x,y,1,0,0,0,-u*x,-u*y,u};m[r+1]=new double[]{0,0,0,x,y,1,-v*x,-v*y,v};
        }
        for(int col=0;col<8;col++){
            int pivot=col;for(int row=col+1;row<8;row++)if(Math.abs(m[row][col])>Math.abs(m[pivot][col]))pivot=row;
            if(Math.abs(m[pivot][col])<1e-10)throw new IllegalArgumentException("無法計算球場校正，請重新點選");
            double[] swap=m[col];m[col]=m[pivot];m[pivot]=swap;double divisor=m[col][col];for(int j=col;j<9;j++)m[col][j]/=divisor;
            for(int row=0;row<8;row++)if(row!=col){double scale=m[row][col];for(int j=col;j<9;j++)m[row][j]-=scale*m[col][j];}
        }
        h=new double[8];for(int i=0;i<8;i++)h[i]=m[i][8];
    }
    public Point project(double x,double y){
        if(!Double.isFinite(x)||!Double.isFinite(y)||x<0||x>1||y<0||y>1)return null;
        double d=h[6]*x+h[7]*y+1;if(Math.abs(d)<1e-8)return null;
        double u=(h[0]*x+h[1]*y+h[2])/d,v=(h[3]*x+h[4]*y+h[5])/d;
        if(!Double.isFinite(u)||!Double.isFinite(v)||u< -7.5||u>7.5||v< -.15||v>14)return null;
        return new Point(u,Math.max(0,v));
    }
    public static String region(Point p){return (p.x()< -1.5?"左側":p.x()>1.5?"右側":"正面")+(Math.abs(p.x())<=2.45&&p.y()<=5.8?"禁區附近":"外圍");}
}
