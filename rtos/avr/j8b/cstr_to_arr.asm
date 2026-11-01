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

.IFNDEF J8BPROC_CSTR_TO_ARR
.include "conv/cstr_to_ram.asm"
.include "j8b/arr_size.asm"

;-----------------------------------------------------------
J8BPROC_CSTR_TO_ARR:
;-----------------------------------------------------------
;Копируем данные из flash в массив
;IN: ACCUM_L/H-адрес на CSTR данные, X-массив,
;ACCCUM_EH/EL-смещение в массиве
;OUT: BoundsException
;MOD: Z,X,ACCUM_H/L
;-----------------------------------------------------------
	PUSH_T16
	PUSH_Z

	MOVW ZL,ACCUM_L
	MCALL J8BPROC_ARR_SIZE
	SUB ACCUM_L,ACCUM_EL
	SBC ACCUM_H,ACCUM_EH
	BRCS _J8BPROC_CSTR_TO_ARR__END
	BREQ _J8BPROC_CSTR_TO_ARR__END

	ADIW XL,OS_J8B_1D_BYTE_ARRAY_HEADER_SIZE
	ADD XL,ACCUM_EL
	ADC XH,ACCUM_EH
	MOVW TEMP_L,ACCUM_L
	MCALL CSTR_TO_RAM_NR

_J8BPROC_CSTR_TO_ARR__END:
	POP_Z
	POP_T16
	RET
.ENDIF
