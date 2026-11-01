/*
 * Copyright 2026 konstantin@5277.ru
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
;TODO использовать _arr_offset.asm

.IFNDEF J8BPROC_INT_TO_HUMAN
.include "conv/num32_to_human.asm"
.include "j8b/arr_size.asm"
;-----------------------------------------------------------
J8BPROC_INT_TO_HUMAN:
;-----------------------------------------------------------
;Конвертируем 32бит число в человекочитаемый вид
;IN: ACCUM_L/H/EL/EH-32бит число, X-массив для записи
;TEMP_L/H-смещение в массиве
;OUT: ACCUM_L-кол-во записанных символов, BoundsException
;MOD: X,ACCUM_EH/EL/H
;-----------------------------------------------------------
	PUSH_T32

	PUSH_A16
	MCALL J8BPROC_ARR_SIZE
	SUBI ACCUM_L,0x0a
	SBCI ACCUM_H,0x00
	BRCS J8BPROC_INT_TO_HUMAN__SKIP
	SUB ACCUM_L,TEMP_L
	SBC ACCUM_H,TEMP_H
	BRCS J8BPROC_INT_TO_HUMAN__SKIP

	POP_A16
	ADIW XL,OS_J8B_1D_BYTE_ARRAY_HEADER_SIZE
	ADD XL,TEMP_L
	ADC XH,TEMP_H
	MCALL NUM32_TO_HUMAN
	RJMP J8BPROC_INT_TO_HUMAN__END
J8BPROC_INT_TO_HUMAN__SKIP:
	POP_A16
	LDI ACCUM_L,0x00
J8BPROC_INT_TO_HUMAN__END:
	POP_T32
	RET
.ENDIF
