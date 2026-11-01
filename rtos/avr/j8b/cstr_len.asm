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

.IFNDEF J8BPROC_CSTR_LEN
;-----------------------------------------------------------
J8BPROC_CSTR_LEN:
;-----------------------------------------------------------
;Определяем конец строки-константы по 0
;IN: ACCCUM_L/H-адрес строки
;OUT: ACCCUM_L/H-размер
;MOD:ACCUM_EL
;-----------------------------------------------------------
	PUSH_Z

	MOVW ZL,ACCUM_L
	LDI ACCUM_L,0x00
	LDI ACCUM_H,0x00
J8BPROC_CSTR_LEN__LOOP:
	LPM ACCUM_EL,Z+
	CPI ACCUM_EL,0x00
	BREQ J8BPROC_CSTR_LEN__END
	ADD ACCUM_L,C0x01
	ADC ACCUM_H,C0x00
	RJMP J8BPROC_CSTR_LEN__LOOP
J8BPROC_CSTR_LEN__END:

	POP_Z
	RET
.ENDIF
