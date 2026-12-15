-- DRF-342 (owner, 2026-12-14): a pod's match length, best of 1, 3 or 5, chosen when the pod is made. Pods made before it
-- get the default, best of 3.
ALTER TABLE pod ADD COLUMN best_of integer NOT NULL DEFAULT 3 CHECK (best_of IN (1, 3, 5));
-- LOB-284: a pod game keeps its pod's match length from its challenge on, also once the pod is gone (DRF-042); null outside
-- a pod. The pod games made before it play best of 3, as their pods do.
ALTER TABLE game ADD COLUMN pod_best_of integer CHECK (pod_best_of IN (1, 3, 5));
UPDATE game SET pod_best_of = 3 WHERE pod_id IS NOT NULL;
