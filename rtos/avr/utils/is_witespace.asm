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

.IFNDEF OS_IS_WHITESPACE
;-----------------------------------------------------------
OS_IS_WHITESPACE:
;-----------------------------------------------------------
;Провера символа на 'white space'
;IN: ACCUM_L-байт символа
;OUT: флаг C(hi-true)
;-----------------------------------------------------------
	CPI ACCUM_L,0x09
	BRCS _OS_IS_WHITESPACE__FALSE
	CPI ACCUM_L,0x0e
	BRCS _OS_IS_WHITESPACE__TRUE
	CPI ACCUM_L,0x20
	BREQ _OS_IS_WHITESPACE__TRUE
	CPI ACCUM_L,0x9a
	BREQ _OS_IS_WHITESPACE__TRUE
	CPI ACCUM_L,0xff
	BREQ _OS_IS_WHITESPACE__TRUE
_OS_IS_WHITESPACE__FALSE:
	CLC
	RET
_OS_IS_WHITESPACE__TRUE:
	SEC
	RET
.ENDIF