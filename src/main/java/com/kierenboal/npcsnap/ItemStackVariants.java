package com.kierenboal.npcsnap;

import java.nio.ByteBuffer;
import java.nio.BufferUnderflowException;

/** Reads quantity thresholds from an item definition in the client's config index. */
final class ItemStackVariants {
    static final int ITEM_ARCHIVE = 10;
    private static final int FIRST_STACK_OPCODE = 100;
    private static final int STACK_SLOTS = 10;

    private final int[] ids = new int[STACK_SLOTS], thresholds = new int[STACK_SLOTS];

    int artworkId(int baseId, int quantity){
        int id = baseId;
        for(int i=0; i<STACK_SLOTS; i++){
            if(thresholds[i] != 0 && quantity >= thresholds[i]) id = ids[i];
        }
        return id;
    }

    static ItemStackVariants decode(byte[] definition){
        if(definition == null) return null;
        ByteBuffer data = ByteBuffer.wrap(definition);
        ItemStackVariants variants = new ItemStackVariants();
        try {
            while(data.hasRemaining()){
                int opcode = Byte.toUnsignedInt(data.get());
                if(opcode == 0) return variants;
                if(opcode >= FIRST_STACK_OPCODE && opcode < FIRST_STACK_OPCODE+STACK_SLOTS){
                    int slot = opcode-FIRST_STACK_OPCODE;
                    variants.ids[slot] = Short.toUnsignedInt(data.getShort());
                    variants.thresholds[slot] = Short.toUnsignedInt(data.getShort());
                } else if(!skipField(data, opcode)){
                    // An unfamiliar definition can still use its quantity-matched native sprite.
                    return null;
                }
            }
        } catch(BufferUnderflowException | IllegalArgumentException ex){
            return null;
        }
        return null;
    }

    private static boolean skipField(ByteBuffer data, int opcode){
        int length;
        if(opcode >= 30 && opcode < 40){
            skipString(data);
            return true;
        }
        switch(opcode){
            case 2: case 3: case 9:
                skipString(data);
                return true;
            case 11: case 15: case 16: case 65: case 160: case 251:
                return true;
            case 13: case 14: case 27: case 42: case 113: case 114: case 115:
                length = 1;
                break;
            case 1: case 4: case 5: case 6: case 7: case 8: case 24: case 26:
            case 75: case 78: case 79: case 90: case 91: case 92: case 93: case 94:
            case 95: case 97: case 98: case 99: case 110: case 111: case 112:
            case 139: case 140: case 148: case 149:
                length = 2;
                break;
            case 23: case 25:
                length = 3;
                break;
            case 12: case 44: case 46: case 47: case 49: case 50: case 51: case 52: case 53: case 54:
                length = 4;
                break;
            case 45: case 48:
                length = 5;
                break;
            case 40: case 41:
                length = Byte.toUnsignedInt(data.get())*4;
                break;
            case 43:
                data.get();
                while(data.get() != 0) skipString(data);
                return true;
            case 161:
                length = Short.toUnsignedInt(data.getShort())*2;
                break;
            case 200: case 201: case 202:
                int headerLength = opcode == 200 ? 2 : (opcode == 201 ? 13 : 15);
                data.position(data.position()+headerLength);
                skipString(data);
                return true;
            case 249:
                int count = Byte.toUnsignedInt(data.get());
                for(int i=0; i<count; i++){
                    boolean string = data.get() == 1;
                    data.position(data.position()+3);
                    if(string) skipString(data);
                    else data.getInt();
                }
                return true;
            default:
                return false;
        }
        data.position(data.position()+length);
        return true;
    }

    private static void skipString(ByteBuffer data){
        while(data.get() != 0){
            // Cache strings are null terminated.
        }
    }
}
