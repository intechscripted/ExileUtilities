package exiles.pages;

import java.util.List;
import java.util.regex.Pattern;

final class UnlockCards {
    // Each composite model contains four ordinary slots and two alternate right-hand slots.
    // Positions are relative to the rendered item's top-left, in Minecraft GUI pixels.
    private static final int[] LEFT = {23,130,237,344,240,347};
    private static final int[] ITEM = {0,1,2,3,11,12};
    private static final int[] STATE = {4,5,6,7,13,14};
    private static final Pattern ID = Pattern.compile("[a-z0-9_.-]+");

    static String at(List<String> data,double x,double y){
        if(y<4 || y>=49)return null;
        for(int slot=LEFT.length-1;slot>=0;slot--){
            if(x<LEFT[slot] || x>=LEFT[slot]+105 || STATE[slot]>=data.size())continue;
            String state=data.get(STATE[slot]);
            if(!("earned".equals(state)||"next".equals(state)||"locked".equals(state)))continue;
            String value=data.get(ITEM[slot]);
            if(value==null || value.isBlank())continue;
            String path=value.split("[#@]",2)[0];
            String id=path.substring(Math.max(path.lastIndexOf('/'),path.lastIndexOf(':'))+1);
            if(ID.matcher(id).matches())return id;
        }
        return null;
    }
}
