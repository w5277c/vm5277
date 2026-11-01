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

.IFNDEF J8BPROC_BYTE_TO_HUMAN
.include "conv/num8_to_human.asm"
.include "j8b/arr_size.asm"
;-----------------------------------------------------------
J8BPROC_BYTE_TO_HUMAN:
;-----------------------------------------------------------
;Конвертируем 8бит число в человекочитаемый вид
;IN: ACCUM_L-8бит число, X-массив для записи
;ACCUM_EL-смещение в массиве
;OUT: ACCUM_L-кол-во записанных символов, BoundsException
;MOD: X,ACCUM_EH/EL/H
;-----------------------------------------------------------
	PUSH TEMP_L

	PUSH ACCUM_L
	MCALL J8BPROC_ARR_SIZE
	SUBI ACCUM_L,0x03
	SBCI ACCUM_H,0x00
	BRCS J8BPROC_BYTE_TO_HUMAN__SKIP
	SUB ACCUM_L,ACCUM_EL
	SBC ACCUM_H,C0x00
	BRCS J8BPROC_BYTE_TO_HUMAN__SKIP

	POP ACCUM_L
	ADIW XL,OS_J8B_1D_BYTE_ARRAY_HEADER_SIZE
	ADD XL,ACCUM_EL
	ADC XH,C0x00
	MCALL NUM8_TO_HUMAN
	RJMP J8BPROC_BYTE_TO_HUMAN__END
J8BPROC_BYTE_TO_HUMAN__SKIP:
	POP ACCUM_L
	LDI ACCUM_L,0x00
J8BPROC_BYTE_TO_HUMAN__END:
	POP TEMP_L
	RET
.ENDIF
