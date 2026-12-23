package io.buildgrid.executor;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * ProcessTreeTerminator
 */
public final class ProcessTreeTerminator {
    
    private static final long GRACE_PERIOD_MS = 500;

    private ProcessTreeTerminator(){}

    public static void terminate(Process process){
        ProcessHandle root = process.toHandle();
        List<ProcessHandle> handles = new ArrayList<>(
            root.descendants().toList()
        );
        handles.add(root);
        for (ProcessHandle handle : handles) {
            if(handle.isAlive()){
                handle.destroy();
            }
        }
        try {
            process.waitFor(
                GRACE_PERIOD_MS,
                TimeUnit.MILLISECONDS
            );
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        } finally {
            for (ProcessHandle handle : handles) {
                if(handle.isAlive()){
                    handle.destroyForcibly();
                }
            }
        }
    }
}