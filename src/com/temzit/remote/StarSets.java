package com.temzit.remote;

/** Generated StarSat NEC code sets. Frame = [addr0, addr1, cmd, ~cmd], LSB first, 38 kHz. */
class StarSets {
    static final String[] NAME = {"irdb: StarSat 120 (Unknown_120)","IR Plus: STAR SAT SR-X 1400D","IR Plus: STARSAT SR-X 1500D / 120","IR Plus: STAR SAT SR-X 1500D MKII","IR Plus: STARSAT SR-C10","IR Plus: STARSAT SR2000HD","Starcom 9947 HD (Starsat sister brand)","IR Plus (bits reversed): STAR SAT SR-X 1400D","IR Plus (bits reversed): STARSAT SR-X 1500D / 120","IR Plus (bits reversed): STAR SAT SR-X 1500D MKII","IR Plus (bits reversed): STARSAT SR-C10","IR Plus (bits reversed): STARSAT SR2000HD","DVBSHD table: SR-X3000HD / X3500 / X3100 / X980HD","DVBSHD table: SR-488HD / SR-6030HD / SR-4070-4090 / SR-1515HD / SR-T30 PRO","DVBSHD table: SR-2000HD EXTREME / SR-8800HD HYPER / SR-2020HD super","DVBSHD table: SR-980HD EXTREME / SR-7050HD","DVBSHD table: SR-9797HD / 9898HD / 9999HD / SR-200HD / SR-2100HD","DVBSHD table: SR-4070-4090 / SR-1515HD group (other code)","DVBSHD table: SR-9100HD (Maxtor group)"};
    static final String[] SRC = {"https://github.com/Lucaslhm/Flipper-IRDB (_Converted_/CSV/S/Starsat/Unknown_120) and https://manuals.plus/devices/irdb/remote/starsat-120","Flipper-IRDB _Converted_/IR_Plus/S/STAR SAT/SR-X 1400D.ir (mute key is a guess)","Flipper-IRDB _Converted_/IR_Plus/S/STARSAT/SR-X 1500D.ir and 120.ir (mute key is a guess)","Flipper-IRDB _Converted_/IR_Plus/S/STAR SAT/SR-X 1500D MKII.ir (mute key is a guess)","Flipper-IRDB _Converted_/IR_Plus/S/STARSAT/SR-C10.ir (power key is a guess: first unnamed key)","Flipper-IRDB _Converted_/IR_Plus/S/STARSAT/SR2000HD.ir (power and mute keys are guesses: first unnamed keys)","Flipper-IRDB Cable_Boxes/Starcom/Starcom_9947_HD.ir","Same as the IR Plus set above with all bits reversed. Guess: the IR Plus conversion may have bit order wrong.","Same as the IR Plus set above with all bits reversed. Guess: the IR Plus conversion may have bit order wrong.","Same as the IR Plus set above with all bits reversed. Guess: the IR Plus conversion may have bit order wrong.","Same as the IR Plus set above with all bits reversed. Guess: the IR Plus conversion may have bit order wrong.","Same as the IR Plus set above with all bits reversed. Guess: the IR Plus conversion may have bit order wrong.","https://dvbshd.blogspot.com/2021/06/remot-control.html (user code 03FC, power 15EA, menu 04FB). Only Power and Menu are listed there. Model match is by list position (guess).","https://dvbshd.blogspot.com/2021/06/remot-control.html (user code 09BF, power DC23, menu D42B). Only Power and Menu are listed. Model match is by list position (guess).","https://dvbshd.blogspot.com/2021/06/remot-control.html (user code 0505, power 0AF5). Only Power is listed. Model match is by list position (guess).","https://dvbshd.blogspot.com/2021/06/remot-control.html (user code 0202, power 0AF5). Only Power is listed. Model match is by list position (guess).","https://dvbshd.blogspot.com/2021/06/remot-control.html (user code 00FF, power 08F7). Only Power is listed. Model match is by list position (guess).","https://dvbshd.blogspot.com/2021/06/remot-control.html (user code 00FF, power 0BF4, menu 10EF). Only Power and Menu are listed. Weak match by list position (guess).","https://dvbshd.blogspot.com/2021/06/remot-control.html (user code 00FF, power 1CE3). Listed at the end of a Maxtor group. Weak match (guess)."};
    static final boolean[] GUESS = {false,false,false,false,true,true,false,true,true,true,true,true,true,true,true,true,true,true,true};
    static final int[][] ADDR = {{64,64},{64,64},{2,2},{255,0},{93,32},{255,0},{128,255},{2,2},{64,64},{255,0},{186,4},{255,0},{3,252},{9,191},{5,5},{2,2},{0,255},{0,255},{0,255}};
    static final String[] TABLE = {
        "POWER=10;SRC=15;EPG=26;MENU=64;EXIT=65;OK=13;INFO=66;VUP=21;VDN=28;CUP=31;CDN=30;RED=22;GRN=23;YEL=24;BLU=25;MUTE=12;0=0;1=1;2=2;3=3;4=4;5=5;6=6;7=7;8=8;9=9;UP=11;DOWN=14;LEFT=16;RIGHT=17",
        "POWER=175;SRC=199;EPG=183;MENU=151;EXIT=7;OK=79;INFO=61;VUP=247;VDN=119;CUP=47;CDN=143;RED=253;GRN=189;YEL=61;BLU=125;MUTE=103;0=255;1=127;2=191;3=63;4=223;5=95;6=159;7=31;8=239;9=111;UP=47;DOWN=143;LEFT=119;RIGHT=247",
        "POWER=175;SRC=15;EPG=157;MENU=253;EXIT=125;OK=79;INFO=189;VUP=87;VDN=199;CUP=135;CDN=7;RED=151;GRN=23;YEL=231;BLU=103;MUTE=207;0=255;1=127;2=191;3=63;4=223;5=95;6=159;7=31;8=239;9=111;UP=135;DOWN=7;LEFT=199;RIGHT=87",
        "POWER=199;SRC=239;EPG=255;MENU=95;EXIT=231;OK=135;INFO=61;VUP=167;VDN=143;CUP=191;CDN=63;RED=31;YEL=127;BLU=159;MUTE=215;0=183;1=111;2=71;3=7;4=79;5=103;6=39;7=119;8=87;9=23;UP=191;DOWN=63;LEFT=143;RIGHT=167",
        "POWER=199;SRC=223;EPG=95;MENU=53;EXIT=231;OK=31;INFO=189;VUP=207;VDN=239;CUP=15;CDN=61;RED=13;GRN=21;YEL=37;BLU=45;0=183;1=111;2=71;3=7;4=79;5=103;6=39;7=119;8=87;9=23;UP=15;DOWN=61;LEFT=239;RIGHT=207",
        "POWER=47;SRC=167;EPG=55;MENU=247;EXIT=125;OK=135;INFO=23;VUP=15;VDN=7;CUP=207;CDN=119;MUTE=175;0=255;1=127;2=191;3=63;4=223;5=95;6=159;7=31;8=239;9=111;UP=207;DOWN=119;LEFT=7;RIGHT=15",
        "POWER=10;MUTE=13;SRC=90;BACK=64;RED=5;GRN=9;YEL=66;UP=0;DOWN=1;LEFT=3;RIGHT=2;OK=31;MENU=26;EXIT=28;VUP=68;VDN=69;CUP=75;CDN=76;EPG=30;INFO=11;0=16;1=17;2=18;3=19;4=20;5=21;6=22;7=23;8=24;9=25",
        "POWER=245;SRC=227;EPG=237;MENU=233;EXIT=224;OK=242;INFO=188;VUP=239;VDN=238;CUP=244;CDN=241;RED=191;GRN=189;YEL=188;BLU=190;MUTE=230;0=255;1=254;2=253;3=252;4=251;5=250;6=249;7=248;8=247;9=246;UP=244;DOWN=241;LEFT=238;RIGHT=239",
        "POWER=245;SRC=240;EPG=185;MENU=191;EXIT=190;OK=242;INFO=189;VUP=234;VDN=227;CUP=225;CDN=224;RED=233;GRN=232;YEL=231;BLU=230;MUTE=243;0=255;1=254;2=253;3=252;4=251;5=250;6=249;7=248;8=247;9=246;UP=225;DOWN=224;LEFT=227;RIGHT=234",
        "POWER=227;SRC=247;EPG=255;MENU=250;EXIT=231;OK=225;INFO=188;VUP=229;VDN=241;CUP=253;CDN=252;RED=248;YEL=254;BLU=249;MUTE=235;0=237;1=246;2=226;3=224;4=242;5=230;6=228;7=238;8=234;9=232;UP=253;DOWN=252;LEFT=241;RIGHT=229",
        "POWER=227;SRC=251;EPG=250;MENU=172;EXIT=231;OK=248;INFO=189;VUP=243;VDN=247;CUP=240;CDN=188;RED=176;GRN=168;YEL=164;BLU=180;0=237;1=246;2=226;3=224;4=242;5=230;6=228;7=238;8=234;9=232;UP=240;DOWN=188;LEFT=247;RIGHT=243",
        "POWER=244;SRC=229;EPG=236;MENU=239;EXIT=190;OK=225;INFO=232;VUP=240;VDN=224;CUP=243;CDN=238;MUTE=245;0=255;1=254;2=253;3=252;4=251;5=250;6=249;7=248;8=247;9=246;UP=243;DOWN=238;LEFT=224;RIGHT=240",
        "POWER=21;MENU=4",
        "POWER=220;MENU=212",
        "POWER=10",
        "POWER=10",
        "POWER=8",
        "POWER=11;MENU=16",
        "POWER=28"};
    static int count() { return NAME.length; }

    /** Returns the 4 frame bytes for a key in a set, or null when the set has no such key. */
    static int[] frame(int set, String key) {
        if (set < 0 || set >= NAME.length) set = 0;
        for (String kv : TABLE[set].split(";")) {
            int e = kv.indexOf('=');
            if (e > 0 && kv.substring(0, e).equals(key.toUpperCase())) {
                int c = Integer.parseInt(kv.substring(e + 1)) & 0xFF;
                return new int[]{ADDR[set][0], ADDR[set][1], c, (~c) & 0xFF};
            }
        }
        return null;
    }
}
