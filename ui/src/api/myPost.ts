import {
  useQuery,
  useMutation,
  UseMutationOptions,
  UseMutationResult,
  UseQueryOptions,
  UseQueryResult,
  useQueryClient,
} from '@tanstack/react-query';
import {
  Post,
  postFromApiResult,
  PostDTO,
} from '../common/models/post';
import { expectNotFound, useApiRequest } from "./apiRequest";
import { useAuth } from "./AuthContext";
import { useUserInfo } from "./userInfo";
import { useContext } from "react";
import { JamSpecificContext } from "../common/components/JamSpecificStyling.tsx";

const myPostQueryKey = (jamId: string) => ["posts", "mine", jamId] as const;

export function useMyPostQuery(
  opts?: Omit<UseQueryOptions<Post | null, Error, Post | null, ReturnType<typeof myPostQueryKey>>, "queryKey" | "queryFn">
): UseQueryResult<Post | null, Error> {
  const theme = useContext(JamSpecificContext);
  const hasAuth = Boolean(useAuth());
  const apiRequest = useApiRequest();
  return useQuery({
    queryKey: myPostQueryKey(theme.jamId),
    queryFn: () =>
      expectNotFound(apiRequest<PostDTO>(`/posts/mine?jamId=${theme.jamId}`)).then(
        (result) => result && postFromApiResult(result)
      ),
    ...opts,
    enabled: hasAuth && (opts?.enabled ?? true),
  });
}

export interface MyPostMutationVariables {
  jamId: string;
  portfolioLinks: string[];
  description: string;
  size: number;
  skillsPossessed: string[];
  skillsSought: string[];
  preferredTools: string[];
  availability: string;
  timezoneOffsets: string[];
  languages: string[];
}

export function useMyPostMutation(
  opts?: UseMutationOptions<Post, Error, MyPostMutationVariables>
): UseMutationResult<Post, Error, MyPostMutationVariables> {
  const theme = useContext(JamSpecificContext);
  const userInfo = useUserInfo();
  const apiRequest = useApiRequest();
  const queryClient = useQueryClient();
  const queryKey = myPostQueryKey(theme.jamId);

  return useMutation({
    ...opts,
    mutationFn: async (variables) => {
      const existing = queryClient.getQueryData<Post | null>(queryKey);
      const payload = {
        ...variables,
        timezoneOffsets: variables.timezoneOffsets.map((offset) => Number(offset)),
      };
      const updatePayload = { ...payload };
      delete (updatePayload as { jamId?: string }).jamId;

      let result;
      if (existing) {
        result = await apiRequest<PostDTO>(`/posts/mine?jamId=${theme.jamId}`, {
          method: "PUT",
          body: {
            ...updatePayload,
            author: userInfo.data?.username,
          },
        });
      } else {
        result = await apiRequest<PostDTO>("/posts", {
          method: "POST",
          body: {
            ...payload,
            authorId: userInfo.data?.id,
            author: userInfo.data?.username,
          },
        });
      }
      return postFromApiResult(result);
    },
    mutationKey: ["posts", "mine", theme.jamId, "update"],
    onSuccess(data, variables, onMutateResult, context) {
      queryClient.invalidateQueries({ queryKey });
      queryClient.invalidateQueries({ queryKey: ["posts", theme.jamId] });
      opts?.onSuccess?.(data, variables, onMutateResult, context);
    },
  });
}

export interface DeleteMyPostMutationVariables {
  postId: string;
}

export interface DeleteMyPostResponse {
  message: string;
}

export function useDeleteMyPostMutation(
  opts?: UseMutationOptions<DeleteMyPostResponse, Error, DeleteMyPostMutationVariables>
): UseMutationResult<DeleteMyPostResponse, Error, DeleteMyPostMutationVariables> {
  const theme = useContext(JamSpecificContext);
  const apiRequest = useApiRequest();
  const queryClient = useQueryClient();
  return useMutation({
    ...opts,
    mutationFn: async (variables) => {
      return apiRequest<DeleteMyPostResponse>(`/posts/mine?jamId=${theme.jamId}`, {
        method: "DELETE",
        body: variables,
      });
    },
    mutationKey: [theme.jamId, "posts", "mine", "delete"],
    onSuccess(data, variables, onMutateResult, context) {
      queryClient.invalidateQueries({ queryKey: myPostQueryKey(theme.jamId) });
      queryClient.invalidateQueries({ queryKey: ["posts", theme.jamId] });
      opts?.onSuccess?.(data, variables, onMutateResult, context);
    },
  });
}
