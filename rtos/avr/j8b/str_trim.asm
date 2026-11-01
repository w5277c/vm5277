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

.IFNDEF J8BPROC_STR_TRIM
.include "j8b/_arr_offset.asm"
.include "uitils/is_whitespace.asm"

;-----------------------------------------------------------
J8BPROC_STR_TRIM:
;-----------------------------------------------------------
;Вырезаем white символы из начала и конца строки
;IN: X-адрес заголовка массива, ACCUM_EL/EH-не нулевая длина
;-----------------------------------------------------------
	CP ACCUM_EL,C0x00
	CPC ACCUM_EH,C0x00
	BRNE PC+0x02
	RET

	MCALL _J8BPROC_ARR_OFFSET								;Проверяем границы и вычисляем адрес ячейки для 1-го массива
.IF OS_FT_ARRAY_INDEX_NOCHECK==0
	BRTC PC+0x02
	RET
.ENDIF

	//PUSH...
	MOVW YL,XL
	MOVW ZL,XL
	MOVW TEMP_L,ACCUM_EL
_J8BPROC_STR_TRIM__PREFIX_LOOP:
	SBIW TEMP_L,0x01
	BRCS _J8BPROC_STR_TRIM__DONE
	LD ACCUM_L,X+
	MCALL OS_IS_WHITESPACE
	BRCS _J8BPROC_STR_TRIM__PREFIX_LOOP
_J8BPROC_STR_TRIM__PREFIX_DONE:
	ADD ZL,ACCUM_EL
	ADC ZH,ACCUM_EH
	MOVW TEMP_L,ACCUM_EL
_J8BPROC_STR_TRIM__POSTFIX_LOOP:
	SBIW TEMP_L,0x01
	BRCS _J8BPROC_STR_TRIM__DONE
	LD ACCUM_L,-Z
	MCALL OS_IS_WHITESPACE
	BRCS _J8BPROC_STR_TRIM__POSTFIX_LOOP
_J8BPROC_STR_TRIM__DONE:
	;X-адрес на второй не пустой символ
	;Y-адрес начала строки
	;Z-адрес на последний не пустой символ
	SBIW XL,0x01
	SUB ZL,XL
	SBC ZH,XH
	MOVW TEMP_L,XL
	SUB TEMP_L,YL
	SBC TEMP_H,YH
	BREQ _J8BPROC_STR_TRIM__SKIP_COPY
	MCALL RAM_COPY16
_J8BPROC_STR_TRIM__SKIP_COPY:
	MOVW ACCUM_L,ZL
	RJMP _J8BPROC_STR_TRIM__END
_J8BPROC_STR_TRIM__EMPTY:
	LDI_A16 0x0000
_J8BPROC_STR_TRIM__END:
	//POP...
	RET
.ENDIF