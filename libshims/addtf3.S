.align 4
.global __addtf3
.type __addtf3, %function

__addtf3:
    ldr q0, [x0]  
    ldr q1, [x1]   
    
    fadd v2.2d, v0.2d, v1.2d
    
    fcmuo v3.2d, v0.2d, v1.2d
    b.any 1f
    
    str q2, [x2]
    ret
    
1:  
    mov x3, #0x0000
    movk x3, #0x8000, lsl #16
    movk x3, #0x7FFF, lsl #32
    dup v3.2d, x3
    
    orr v2.16b, v2.16b, v3.16b
    str q2, [x2]
    ret
.size __addtf3, .-__addtf3