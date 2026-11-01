/*
 * Copyright 2025 konstantin@5277.ru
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
package ru.vm5277.common.cg;

public class DataSymbol {
	private int				resId;
	private	String			label;
	private	int				size;
	private	Object			value;
	
	public DataSymbol(int resId, String label, int size, Object value) {
		this.resId = resId;
		this.label = label;
		this.size = size;
		this.value = value;
	}
	
	public int getResId() {
		return resId;
	}
	
	public String getLabel() {
		return label;
	}

	public int getSize() {
		return size;
	}
	
	public Object getValue() {
		return value;
	}
}
