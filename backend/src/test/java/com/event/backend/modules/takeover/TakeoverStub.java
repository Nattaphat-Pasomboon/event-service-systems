package com.event.backend.modules.takeover;

import com.event.backend.modules.takeover.service.TakeoverService;

import static org.mockito.Mockito.mock;

/** สำหรับเทสต์ controller ที่ไม่เกี่ยวกับการดูแลแทน: ผู้เรียกคือผู้จัดงานเอง จึงคืนผู้เรียกกลับตามเดิม */
public final class TakeoverStub {

    private TakeoverStub() {
    }

    public static TakeoverService passThrough() {
        return mock(TakeoverService.class, invocation -> invocation.getArgument(0));
    }
}
