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

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import ru.vm5277.common.LabelNames;
import ru.vm5277.common.cg.items.CGIAsmCall;
import ru.vm5277.common.cg.items.CGIAsmCondJump;
import ru.vm5277.common.cg.items.CGIAsmJump;
import ru.vm5277.common.cg.items.CGIAsmLd;
import ru.vm5277.common.cg.items.CGIAsmLdLabel;
import ru.vm5277.common.cg.items.CGIAsmSkipInstr;
import ru.vm5277.common.cg.items.CGIContainer;
import ru.vm5277.common.cg.items.CGIText;
import ru.vm5277.common.cg.items.CGItem;
import ru.vm5277.common.cg.scopes.CGLabelScope;
import ru.vm5277.common.cg.scopes.CGScope;
import ru.vm5277.common.exceptions.CompileException;

public abstract class CodeOptimizer {

	public abstract void accNarrowing(List<CGItem> list, byte[] accRegs) throws CompileException;
	public abstract boolean optimizeJumpInstr(List<CGItem> list) throws CompileException;
	public abstract boolean optimizeBranchInstr(List<CGItem> list) throws CompileException;
//	public abstract void optimizeBranchChains(CGScope scope) throws CompileException;
	public abstract void optimizeBaseInstr(CGScope scope) throws CompileException;
	
	public void optimizeRegLoad(CGScope scope) {
		ArrayList<CGItem> list = new ArrayList();
		CodeGenerator.treeToList(scope, list);

		for(int i=0; i<list.size()-1; i++) {
			CGItem item1 = list.get(i);
			if(item1 instanceof CGIAsmLd && !item1.isDisabled()) {
				CGIAsmLd regLoad1 = (CGIAsmLd)item1;
				for(int j=i+1; j<list.size();j++) {
					CGItem item2 = list.get(j);
					if(item2.isDisabled()) {
						continue;
					}
					
					if(!(item2 instanceof CGIAsmLd)) {
						break;
					}

					CGIAsmLd regLoad2 = (CGIAsmLd)item2;
					if(regLoad1.getReg().equalsIgnoreCase(regLoad2.getReg())) {
						regLoad1.disable();
						break;
					}
				}
			}
		}
	}

	public void optimizeAfterJump(CGScope scope) {
		ArrayList<CGItem> list = new ArrayList();
		boolean changed=true;
		while(changed) {
			list.clear();
			CodeGenerator.treeToList(scope, list);
		
			changed=false;
			for(int i=0; i<list.size()-1; i++) {
				CGItem item1 = list.get(i);
				if(item1 instanceof CGIAsmSkipInstr) {
					i++;
					continue;
				}
				if(item1 instanceof CGIAsmJump) {
					CGIAsmJump jump = (CGIAsmJump)item1;
					i++;
					for(;i<list.size();i++) {
						CGItem item2 = list.get(i);
						if(item2 instanceof CGLabelScope) {
							break;
						}
						if(!(item2 instanceof CGIText) && !item2.isDisabled()) {
							item2.disable();
							changed=true;
						}
					}
				}
			}
		}
	}
	
	protected boolean optimizeEmptyJumps(CGScope scope) {
		boolean result=false;
		
		ArrayList<CGItem> list = new ArrayList();
		boolean changed=true;
		while(changed) {
			list.clear();
			CodeGenerator.treeToList(scope, list);
		
			changed=false;
			for(int i=0; i<list.size()-1; i++) {
				CGItem item1 = list.get(i);
				if(item1 instanceof CGIAsmJump) {
					CGIAsmJump jump = (CGIAsmJump)item1;
					i++;
					for(;i<list.size()-1;i++) {
						CGItem item2 = list.get(i);
						if(item2 instanceof CGLabelScope) {
							String name = ((CGLabelScope)item2).getName();
							if(jump.getLabelName().equalsIgnoreCase(name)) {
								jump.disable();
								changed=true;
								result=true;
							}
						}
						else {
							i--;
							break;
						}
					}
				}
			}
		}
		return result;
	}
	
	public void optimizePushConst(CGScope scope, char iReg) {
		ArrayList<CGItem> list=new ArrayList();
		CodeGenerator.treeToList(scope, list, "ConstToCellBy"+iReg, true);
		
		for(int i=0; i<list.size()-1; i++) {
			CGItem item1 = list.get(i);
			CGItem item2 = list.get(i+1);
			if(item1 instanceof CGIContainer && ("ConstToCellBy"+iReg).equals(((CGIContainer)item1).getTag())) {
				CGIContainer cont1 = (CGIContainer)item1;
				if(item2 instanceof CGIContainer && ("ConstToCellBy"+iReg).equals(((CGIContainer)item2).getTag())) {
					CGIContainer cont2 = (CGIContainer)item2;
					cont1.getItems().get(cont1.getItems().size()-1).disable();
					cont2.getItems().get(0).disable();
				}
			}
		}
	}

	public void removeUnusedLabels(CGScope scope, CGLabelScope... lbScopes) {
		ArrayList<CGItem> list = new ArrayList();
		Map<String, CGLabelScope> labels = new HashMap<>();
		Set<String> usedLabels = new HashSet<>();
		
		CodeGenerator.treeToList(scope, list);
		
		for(int i=0; i<list.size(); i++) {
			CGItem item = list.get(i);
			if(item instanceof CGIAsmJump) {
				usedLabels.add(((CGIAsmJump)item).getLabelName().toLowerCase());
			}
			else if(item instanceof CGIAsmCondJump) {
				if(((CGIAsmCondJump)item).isExpansionRequired()) {
					usedLabels.add(((CGIAsmCondJump)item).getJumpInstr().getLabelName().toLowerCase());
				}
				else {
					usedLabels.add(((CGIAsmCondJump)item).getLabelName().toLowerCase());
				}
			}
			else if(item instanceof CGIAsmLdLabel) {
				usedLabels.add(((CGIAsmLdLabel)item).getLabelName().toLowerCase());
			}
			else if(item instanceof CGIAsmCall) {
				usedLabels.add(((CGIAsmCall)item).getLabelName().toLowerCase());
			}
			else if(item instanceof CGLabelScope) {
				CGLabelScope label = (CGLabelScope)item;
				if(label.isUsed() && !label.isPersist()) {
					labels.put(label.getName().toLowerCase(), label);
				}
			}
		}

		l1:		
		for(String labelName : labels.keySet()) {
			if(!usedLabels.contains(labelName)) {
				if(!LabelNames.MAIN.equalsIgnoreCase(labelName)) {
					for(CGLabelScope lbScope : lbScopes) {
						if(null != lbScope && lbScope.getName().equalsIgnoreCase(labelName)) {
							continue l1;
						}
					}
					CGLabelScope lbScope = labels.get(labelName);
					if(!lbScope.isDisabled()) {
						lbScope.disable();
					}
				}
			}
		}
	}

	
	public void optimizeJumpChains(CGScope scope) {
		ArrayList<CGItem> list = new ArrayList();
		Map<String,String> replacementMap = new HashMap<>();
		boolean structureChanged = true;
		
		while(structureChanged) {
			structureChanged = false;
			
			list.clear();
			replacementMap.clear();
			
			optimizeEmptyJumps(scope);
			CodeGenerator.treeToList(scope, list);

			for(int i=1; i<list.size()-1; i++) {
				CGItem item = list.get(i);
				if(item instanceof CGLabelScope) {
					String name = ((CGLabelScope)item).getName();
					if(list.get(i-1) instanceof CGIAsmJump) {
						CGItem nextItem = list.get(i+1);
						if(nextItem instanceof CGIAsmJump) {
							if(!((CGIAsmJump)nextItem).isExternal() && !name.equals(((CGIAsmJump)nextItem).getLabelName())) {
								replacementMap.put(name, ((CGIAsmJump)nextItem).getLabelName());
								item.disable();
								nextItem.disable();
								structureChanged = true;
							}
						}
					}
					else if(list.get(i-1) instanceof CGIAsmCondJump) {
						CGIAsmCondJump acj = (CGIAsmCondJump)list.get(i-1);
						if(!acj.isExpansionRequired()) {
							CGItem nextItem = list.get(i+1);
							if(nextItem instanceof CGIAsmJump) {
								if(!((CGIAsmJump)nextItem).isExternal() && !name.equals(((CGIAsmJump)nextItem).getLabelName())) {
									replacementMap.put(name, ((CGIAsmJump)nextItem).getLabelName());
								}
							}
						}
					}
				}
			}

			if(replacementMap.isEmpty()) {
//				removeUnusedLabels(scope);
				break;
			}
			
			boolean changed=true;
			while(changed) {
				changed = false;
				for (String source : replacementMap.keySet()) {
					String target = replacementMap.get(source);
					String newTarget = replacementMap.get(target);
					if(null!=newTarget) {
						replacementMap.put(source, newTarget);
						changed = true;

					}
				}
			}

			for(CGItem item : list) {
				if(!item.isDisabled()) {
					if(item instanceof CGIAsmJump) {
						CGIAsmJump oldJump = (CGIAsmJump)item;
						String target = replacementMap.get(oldJump.getLabelName());
						if(null!=target) {
							oldJump.setLabelName(target);
						}
					}
					else if(item instanceof CGIAsmCondJump) {
						CGIAsmCondJump oldJump = (CGIAsmCondJump)item;
						String target = replacementMap.get(oldJump.getLabelName());
						if(null!=target) {
							oldJump.setLabelName(target);
						}
					}
				}
			}
		}		
	}
	
	public void removeDisabled(ArrayList<CGItem> list) {
		for(CGItem item : new ArrayList<>(list)) {
			if(item.isDisabled()) {
				list.remove(item);
			}
		}
	}
}
