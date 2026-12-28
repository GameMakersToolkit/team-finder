import { useQuery, UseQueryOptions, UseQueryResult } from '@tanstack/react-query';
import { useEffect } from "react";
import { NotAuthorizedError, useApiRequest } from "./apiRequest";
import { useAuth, useAuthActions } from "./AuthContext";
import { getJamId } from "../common/utils/getJamId.ts";
import { UserInfo } from "../common/models/userInfo.ts";

export function useUserInfo(
  opts?: Omit<UseQueryOptions<UserInfo, Error, UserInfo, readonly [string, string]>, "queryKey" | "queryFn">
): UseQueryResult<UserInfo | null, Error> {
  const jamId = getJamId();
  const hasAuth = Boolean(useAuth());
  const { logout } = useAuthActions();
  const apiRequest = useApiRequest();
  const queryResult = useQuery({
    queryKey: ["userInfo", jamId] as const,
    queryFn: () => apiRequest<UserInfo>(`/${jamId}/userinfo`),
    ...opts,
    enabled: hasAuth && Boolean(jamId) && (opts?.enabled ?? true),
    staleTime: opts?.staleTime ?? 300000, // 5 minutes
    retry: opts?.retry ?? 0,
  });

  useEffect(() => {
    if (queryResult.status === "error" && queryResult.error instanceof NotAuthorizedError) {
      logout(jamId);
    }
  }, [jamId, logout, queryResult.error, queryResult.status]);

  return queryResult;
}
