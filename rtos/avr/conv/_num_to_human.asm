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

.IFNDEF _NUM_TO_HUMAN__DIVLOOP_DONE
_NUM_TO_HUMAN__DIVLOOP_DONE:
	MOV ACCUM_L,RESULT
	CPI RESULT,0x00
	BRNE _NUM_TO_HUMAN__WRITELOOP
	LDI ACCUM_H,'0'
	ST X,ACCUM_H
	LDI ACCUM_L,0x01
	RJMP _NUM_TO_HUMAN__END

_NUM_TO_HUMAN__WRITELOOP:
	POP ACCUM_H
	SUBI ACCUM_H,low(-0x30)
	ST X+,ACCUM_H
	DEC RESULT
	BRNE _NUM_TO_HUMAN__WRITELOOP
_NUM_TO_HUMAN__END:
	POP RESULT
	RET
.ENDIF

