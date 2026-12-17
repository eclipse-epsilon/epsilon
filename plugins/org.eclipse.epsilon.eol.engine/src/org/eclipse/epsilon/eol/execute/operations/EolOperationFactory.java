/*******************************************************************************
 * Copyright (c) 2008-2019 The University of York.
 * This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 * 
 * Contributors:
 *     Dimitrios Kolovos - initial API and implementation
 *     Antonio Garcia-Dominguez - revised assertions
 *     Sina Madani - parallel operations, automatic substitution
 ******************************************************************************/
package org.eclipse.epsilon.eol.execute.operations;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import org.eclipse.epsilon.common.util.StringUtil;
import org.eclipse.epsilon.eol.execute.context.IEolContext;
import org.eclipse.epsilon.eol.execute.context.concurrent.IEolContextParallel;
import org.eclipse.epsilon.eol.execute.operations.declarative.*;
import org.eclipse.epsilon.eol.execute.operations.declarative.concurrent.*;
import org.eclipse.epsilon.eol.execute.operations.simple.assertions.*;
import org.eclipse.epsilon.eol.models.IModel;

public class EolOperationFactory {
	
	protected final Map<String, AbstractOperation> operationCache = new HashMap<>(64);
	
	public EolOperationFactory() {
		setOperation("assert", new AssertOperation());
		setOperation("assertError", new AssertErrorOperation());
		setOperation("atLeastNMatch", new NMatchOperation(NMatchOperation.MatchMode.MINIMUM));
		setOperation("atMostNMatch", new NMatchOperation(NMatchOperation.MatchMode.MAXIMUM));
		setOperation("collect", new CollectOperation());
		setOperation("count", new CountOperation());
		setOperation("exists", new ExistsOperation());
		setOperation("none", new NMatchOperation(NMatchOperation.MatchMode.EXACT, 0));
		setOperation("one", new NMatchOperation(NMatchOperation.MatchMode.EXACT, 1));
		setOperation("nMatch", new NMatchOperation(NMatchOperation.MatchMode.EXACT));
		setOperation("forAll", new ForAllOperation());
		setOperation("reject", new RejectOperation());
		setOperation("rejectOne", new RejectOneOperation());
		setOperation("select", new SelectOperation());
		setOperation("selectOne", new SelectOneOperation());
		setOperation("selectFirst", new SelectFirstOperation());
		setOperation("aggregate", new AggregateOperation());
		setOperation("closure", new ClosureOperation());
		setOperation("sortBy", new SortByOperation());
		setOperation("mapBy", new MapByOperation());
		setOperation("as", new AsOperation());
		setOperation("find", new FindOperation());
		setOperation("findOne", new FindOneOperation());
		setOperation("parallelCount", new ParallelCountOperation());
		setOperation("parallelSelect", new ParallelSelectOperation());
		setOperation("parallelSelectOne", new ParallelSelectOneOperation());
		setOperation("parallelReject", new ParallelRejectOperation());
		setOperation("parallelRejectOne", new ParallelRejectOneOperation());
		setOperation("parallelOne", new ParallelNMatchOperation(NMatchOperation.MatchMode.EXACT, 1));
		setOperation("parallelNone", new ParallelNMatchOperation(NMatchOperation.MatchMode.EXACT, 0));
		setOperation("parallelNMatch", new ParallelNMatchOperation(NMatchOperation.MatchMode.EXACT));
		setOperation("parallelAtMostNMatch", new ParallelNMatchOperation(NMatchOperation.MatchMode.MAXIMUM));
		setOperation("parallelAtLeastNMatch", new ParallelNMatchOperation(NMatchOperation.MatchMode.MINIMUM));
		setOperation("parallelExists", new ParallelExistsOperation());
		setOperation("parallelForAll", new ParallelForAllOperation());
		setOperation("parallelCollect", new ParallelCollectOperation());
		setOperation("parallelSortBy", new ParallelSortByOperation());
		setOperation("parallelMapBy", new ParallelMapByOperation());
		createCache();
	}
	
	/**
	 * For backwards compatibility with 1.5
	 * @deprecated Add methods to the cache in the constructor instead
	 */
	@Deprecated
	protected void createCache() {}
	
	/**
	 * Retrieves the exact operation based on the given name.
	 * 
	 * @param name The operation name.
	 * @return The operation, or <code>null</code> if no operation could be found.
	 */
	public AbstractOperation getOperation(String name) {
		return operationCache.get(name);
	}
	
	@Deprecated
	public AbstractOperation getOperationFor(String name) {
		return operationCache.get(name);
	}
	
	public void setOperation(String name, AbstractOperation operation) {
		operationCache.put(name, operation);
	}
	
	public void removeOperation(String name) {
		operationCache.remove(name);
	}
	
	/**
	 * 
	 * @param name The operation name
	 * @param owningModel 
	 * @param target 
	 * @param context The context
	 * @return An optimal implementation for the requested operation, based on the context's state.
	 * @since 1.6
	 */
	public AbstractOperation getOptimisedOperation(String name, Object target, IModel owningModel, IEolContext context) {
		AbstractOperation originalOp = operationCache.get(name);
		if (isOverridenDelegate(originalOp)) {
			return originalOp;
		}
		if (originalOp != null && context instanceof IEolContextParallel &&
			target instanceof Collection &&
			((IEolContextParallel) context).isParallelisationLegal() &&
			!name.startsWith("parallel") &&
			((Collection<?>) target).size() >= ((IEolContextParallel) context).getParallelism()
		) {
			AbstractOperation parallelOp = operationCache.get("parallel" + StringUtil.firstToUpper(name));
			if (parallelOp != null) return parallelOp;
		}
		if (originalOp == null && name.startsWith("sequential")) {
			AbstractOperation sequentialOp = operationCache.get(StringUtil.firstToLower(name.substring(10)));
			if (sequentialOp != null) return sequentialOp;
		}
		return originalOp;
	}
	
	/**
	 * Checks whether the given operation is a {@linkplain DelegateBasedOperation} and if so, whether
	 * its delegate operation is unknown (built-in) to this factory.
	 * 
	 * @param operation The operation to test.
	 * @return <code>true</code> if the operation has an unrecognised delegate, <code>false</code> otherwise.
	 * @since 1.6
	 */
	public boolean isOverridenDelegate(AbstractOperation operation) {
		if (operation instanceof DelegateBasedOperation<?>) {
			AbstractOperation delegate = ((DelegateBasedOperation<?>) operation).getDelegateOperation();
			if (delegate == null) return false;
			else {
				Class<? extends AbstractOperation> delegateClass = delegate.getClass();
				for (AbstractOperation op : operationCache.values()) {
					if (op.getClass() == delegateClass) return false;
				}
				return true;
			}
		}
		else return false;
	}
}
