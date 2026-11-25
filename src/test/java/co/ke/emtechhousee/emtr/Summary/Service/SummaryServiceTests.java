package co.ke.emtechhousee.emtr.Summary.Service;

import org.junit.jupiter.api.Test;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SummaryServiceTest {

    @Test
    void applyBranchSelectionOverridesConfiguredBranchWithRenderBranch() throws Exception {
        SummaryService service = new SummaryService(
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null
        );

        Class<?> selectionType = Arrays.stream(SummaryService.class.getDeclaredClasses())
                .filter(clazz -> "BalanceSourceSelection".equals(clazz.getSimpleName()))
                .findFirst()
                .orElseThrow(AssertionError::new);
        Constructor<?> selectionConstructor = selectionType.getDeclaredConstructor(String.class, String.class, String.class, String.class);
        selectionConstructor.setAccessible(true);
        Object selection = selectionConstructor.newInstance("tag-1", "CORE", "BR-A", "Branch A");

        Class<?> branchContextType = Arrays.stream(SummaryService.class.getDeclaredClasses())
                .filter(clazz -> "BranchRenderContext".equals(clazz.getSimpleName()))
                .findFirst()
                .orElseThrow(AssertionError::new);
        Constructor<?> branchContextConstructor = branchContextType.getDeclaredConstructor(String.class, String.class, Long.class);
        branchContextConstructor.setAccessible(true);
        Object branchContext = branchContextConstructor.newInstance("BR-B", "Branch B", 42L);

        Method applyBranchSelection = SummaryService.class.getDeclaredMethod("applyBranchSelection", selectionType, branchContextType);
        applyBranchSelection.setAccessible(true);
        Object result = applyBranchSelection.invoke(service, selection, branchContext);

        Method tagAccessor = result.getClass().getMethod("tag");
        Method typeAccessor = result.getClass().getMethod("type");
        Method branchCodeAccessor = result.getClass().getMethod("branchCode");
        Method branchNameAccessor = result.getClass().getMethod("branchName");

        assertEquals("tag-1", tagAccessor.invoke(result));
        assertEquals("CORE", typeAccessor.invoke(result));
        assertEquals("BR-B", branchCodeAccessor.invoke(result));
        assertEquals("Branch B", branchNameAccessor.invoke(result));
    }

    @Test
    void resolveBranchRenderContextsSortsBranchesByCodeAscending() throws Exception {
        SummaryService service = new SummaryService(
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null, null, null, null
        );

        Method method = SummaryService.class.getDeclaredMethod("sortBranchRenderContexts", List.class);
        method.setAccessible(true);

        Class<?> branchContextType = Arrays.stream(SummaryService.class.getDeclaredClasses())
                .filter(clazz -> "BranchRenderContext".equals(clazz.getSimpleName()))
                .findFirst()
                .orElseThrow(AssertionError::new);
        Constructor<?> branchContextConstructor = branchContextType.getDeclaredConstructor(String.class, String.class, Long.class);
        branchContextConstructor.setAccessible(true);

        List<Object> unsortedContexts = List.of(
                branchContextConstructor.newInstance("BR-B", "Branch B", 2L),
                branchContextConstructor.newInstance("BR-A", "Branch A", 1L),
                branchContextConstructor.newInstance("BR-C", "Branch C", 3L)
        );

        @SuppressWarnings("unchecked")
        List<Object> sortedContexts = (List<Object>) method.invoke(service, unsortedContexts);

        Method branchCodeAccessor = branchContextType.getMethod("branchCode");
        assertEquals("BR-A", branchCodeAccessor.invoke(sortedContexts.get(0)));
        assertEquals("BR-B", branchCodeAccessor.invoke(sortedContexts.get(1)));
        assertEquals("BR-C", branchCodeAccessor.invoke(sortedContexts.get(2)));
    }
}
