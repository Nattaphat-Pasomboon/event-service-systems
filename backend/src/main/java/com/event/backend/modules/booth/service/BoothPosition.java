package com.event.backend.modules.booth.service;

import com.event.backend.common.exception.BusinessException;
import com.event.backend.modules.event.entity.EventBooth;

import java.util.Objects;

/** กติกาตำแหน่งบนผังที่การแก้บูธรายตัวและการบันทึกผังใช้ร่วมกัน */
final class BoothPosition {

    private BoothPosition() {
    }

    static void requirePair(Integer posX, Integer posY) {
        if ((posX == null) != (posY == null)) {
            throw new BusinessException("ตำแหน่งบูธต้องมีทั้ง posX และ posY");
        }
    }

    /** การวางบูธที่ยังไม่มีตำแหน่งไม่นับเป็นการย้าย */
    static boolean moves(EventBooth booth, Integer posX, Integer posY) {
        return booth.getPosX() != null
                && (!Objects.equals(booth.getPosX(), posX) || !Objects.equals(booth.getPosY(), posY));
    }
}
