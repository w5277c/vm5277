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

.IFNDEF J8BPROC_ARR_EQUALS8
.include "j8b/_arr_offset.asm"
.include "mem/ram_compare.asm"

;-----------------------------------------------------------
J8BPROC_ARR_EQUALS8:
;-----------------------------------------------------------
;Сравнение содержимого одномерных массивов заданной длиной
;IN: X-адрес заголовка массива1, ACCUM_EL/EH-длина
;Y-адрес заголовка массива2
;OUT: C-(true-идентичны),BoundsException
;MOD: Y,X,ACCUM_L/H,TEMP_L/H
;-----------------------------------------------------------
	CP ACCUM_L,C0x00
	CPC ACCUM_H,C0x00
	BRNE PC+0x03
	CLS
	RJMP _J8BPROC_ARR_EQUALS8__END

	LDI_A16 0x0000
	MCALL _J8BPROC_ARR_OFFSET								;Проверяем границы и вычисляем адрес ячейки для 1-го массива
.IF OS_FT_ARRAY_INDEX_NOCHECK==0
	BRTS _J8BPROC_ARR_EQUALS8__END
.ENDIF

	PUSH_X													;Проверяем границы и вычисляем адрес ячейки для 2-го массива
	MCALL _J8BPROC_ARR_OFFSET
	MOVW YL,XL
	POP_X
.IF OS_FT_ARRAY_INDEX_NOCHECK==0
	BRTS _J8BPROC_ARR_EQUALS8__END
.ENDIF
	PUSH_T16
	MOVW TEMP_L,ACCUM_EL									;Сверяем данные
	MCALL OS_RAM_COMPARE_NR
	CLC
	BRNE PC+0x02
	SEC
	POP_T16

_J8BPROC_ARR_EQUALS8__END:
	RET
.ENDIF
