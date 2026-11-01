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
package ru.vm5277.common.cg.items;

import java.util.ArrayList;
import java.util.List;
import ru.vm5277.common.cg.scopes.CGScope;
import ru.vm5277.common.exceptions.CompileException;

public class CGIContainer extends CGItem {
	protected	final	List<CGItem>	items	= new ArrayList<>();
	private				int				pos		= 0;
	private				String			tag;
	
	public CGIContainer() {
		tag = "";
	}
	
	// Если указан тег, то оптимизатор будет рассматривать контейнер как единое целое(раскрытие вложенностей в список производиться не будет)
	public CGIContainer(String tag) {
		this.tag = tag;
	}
	
	public void begin() {
		pos = 0;
	}

	public void append(CGItem item) {
		if(null!=item) {
			items.add(item);
			pos = items.size()-1;
		}
	}
	
	public void prepend(CGItem item) {
		items.add(0, item);
		pos = 1;
	}

	public void insert(CGItem item) {
		items.add(pos++, item);
	}
	
	public void insert(CGScope curScope, CGScope newScope) {
		int index = items.indexOf(curScope);
		if(-1==index) {
			items.add(newScope);
		}
		else {
			items.add(index, newScope);
		}
	}
	
	
	public void replace(CGScope oldScope, CGScope newScope) {
		int index = items.indexOf(oldScope);
		if(-1==index) {
			items.add(newScope);
			pos = items.size()-1;
		}
		else {
			items.set(index, newScope);
		}
	}

	public boolean contains(CGItem item) {
		return items.contains(item);
	}
	
	public void remove(CGItem item)  {
		items.remove(item);
	}
	
	public void clear() {
		items.clear();
	}
	
	public List<CGItem> getItems() {
		return items;
	}
	
	public boolean isEMpty() {
		return items.isEmpty();
	}
	
	@Override
	public String getSource() throws CompileException {
		StringBuilder sb = new StringBuilder();
		
		for(CGItem item : items) {
			if(!item.isDisabled()) {
				if(item instanceof CGIAsmIReg) {
					sb.append(((CGIAsmIReg)item).getPrefCont().getSource());
					sb.append(item.getSource());
					sb.append(((CGIAsmIReg)item).getPostCont().getSource());
				}
				else {
					sb.append(item.getSource());
				}
			}
		}

		return sb.toString();
	}
	
	public String dumpTree(String indent, boolean includeDisabled) throws CompileException {
		StringBuilder sb = new StringBuilder();
		sb.append(indent).append("+-- ").append(this.getClass().getSimpleName());
		
		if (tag != null && !tag.isEmpty()) {
			sb.append(" [tag=\"").append(tag).append("\"]");
		}
		
		if (items.isEmpty()) {
			sb.append(" (empty)\n");
			return sb.toString();
		}
		
		sb.append("\n");
		
		String childIndent = indent + "  ";
		boolean lastWasContainer = false;
		
		for (int i = 0; i < items.size(); i++) {
			CGItem item = items.get(i);
			
			if (!includeDisabled && item.isDisabled()) {
				continue;
			}
			
			boolean isLast = (i == items.size() - 1);
			
			if (item instanceof CGIContainer) {
				sb.append(indent).append(isLast ? "  " : "| ");
				sb.append(((CGIContainer)item).dumpTree(childIndent, includeDisabled));
				lastWasContainer = true;
			} else {
				sb.append(indent).append(isLast ? "  " : "| ");
				sb.append("|-").append(item.getClass().getSimpleName() + "" + item.getSource());
				
/*				// Дополнительная информация для различных типов
				if (item instanceof CGIAsmIReg) {
					sb.append(" (register)");
				} else if (item instanceof CGIConst) {
					sb.append(" (constant)");
				}
				// Добавьте другие типы по необходимости
*/				
				if (item.isDisabled()) {
					sb.append(" [DISABLED]");
				}
				
				sb.append("\n");
				lastWasContainer = false;
			}
		}
		
		return sb.toString();
	}
	
	public String getTag() {
		return tag;
	}
}
