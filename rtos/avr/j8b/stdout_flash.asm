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

.IFNDEF J8BPROC_STDOUT_FLASH
.include "stdio/out_rombytes.asm"
;-----------------------------------------------------------
J8BPROC_STDOUT_FLASH:
;-----------------------------------------------------------
;Выводим весь одномерный byte массив
;IN: ACCUM_L/H-адрес заголовка FlashData
;-----------------------------------------------------------
	PUSH_Z
	PUSH_T16

	MOVW ZL,ACCUM_L
	LPM TEMP_L,Z+
	LPM TEMP_H,Z+
	CP TEMP_L,C0x00
	CPC TEMP_H,C0x00
	BREQ _J8BPROC_STDOUT_FLASH__END
	MCALL OS_OUT_ROMBYTES

_J8BPROC_STDOUT_FLASH__END:
	POP_T16
	POP_Z
	RET
.ENDIF
