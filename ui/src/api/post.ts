import {
    UseMutationOptions,
    UseMutationResult,
    useMutation,
    useQuery,
    useQueryClient,
    UseQueryResult
} from '@tanstack/react-query';
import {useApiRequest} from "./apiRequest.ts";
import {PostResponseDTO, postFromApiResult, PostResponse} from '../common/models/post.ts';
import { getJamId } from "../common/utils/getJamId.ts";
import { useMutationWithInvalidation } from "./mutationFactory.ts";

export interface FavouritesListResponse {
    discordId: string;
    postIds: string[];
}

export function usePosts(searchParams: URLSearchParams): UseQueryResult<PostResponse, Error> {
    const apiRequest = useApiRequest();
    const jamId = getJamId();

    const isOnlyBookmarked = searchParams.get('bookmarked') === "true"
    const path = isOnlyBookmarked ? "posts/favourites" : "posts"
    const url = `/${path}?${searchParams}&jamId=${jamId}`

    return useQuery({
        queryKey: ["posts", jamId, path, Object.fromEntries(searchParams)],
        queryFn: () => {
            return apiRequest<PostResponseDTO>(url, {method: "GET"});
        },
        select: (result: PostResponseDTO) => {
            return {
                posts: result.posts.map(postFromApiResult),
                pagination: result.pagination
            }
        },
    });
}

const REPORT_POST_QUERY_KEY = ["posts", "report"] as const;

export interface ReportPostMutationVariables {
    id: string;
}

export function useReportPostMutation(
    opts?: UseMutationOptions<void, Error, ReportPostMutationVariables>
): UseMutationResult<void, Error, ReportPostMutationVariables> {
    const apiRequest = useApiRequest();
    return useMutationWithInvalidation({
        opts,
        mutationKey: ["posts", "report"],
        invalidateKey: REPORT_POST_QUERY_KEY,
        mutationFn: async (variables) => {
            await apiRequest<void>("/posts/report", {
                method: "POST",
                body: variables,
            });
        },
    })
}

const REPORT_DMS_POST_QUERY_KEY = ["posts", "report-unable-to-contact"] as const;

export interface ReportBrokenDMsPostMutationVariables {
    id: string;
}

export function useReportBrokenDMsPostMutation(
    opts?: UseMutationOptions<void, Error, ReportBrokenDMsPostMutationVariables>
): UseMutationResult<void, Error, ReportBrokenDMsPostMutationVariables> {
    const apiRequest = useApiRequest();
    return useMutationWithInvalidation({
        opts,
        mutationKey: ["posts", "report-unable-to-contact"],
        invalidateKey: REPORT_DMS_POST_QUERY_KEY,
        mutationFn: async (variables) => {
            await apiRequest<void>("/posts/report-unable-to-contact", {
                method: "POST",
                body: variables,
            });
        },
    })
}

export interface FavouritePostMutationVariables {
    postId: string;
    isFavourite?: boolean;
}

export function useFavouritePostMutation(
    opts?: UseMutationOptions<FavouritesListResponse, Error, FavouritePostMutationVariables>
): UseMutationResult<FavouritesListResponse, Error, FavouritePostMutationVariables> {
    const apiRequest = useApiRequest();
    const queryClient = useQueryClient();
    return useMutation({
        ...opts,
        mutationKey: ["posts", "favourite"],
        mutationFn: async (variables) => {
            const method = variables.isFavourite ? "POST" : "DELETE";
            return apiRequest<FavouritesListResponse>("/favourites", {
                method,
                body: { postId: variables.postId },
            });
        },
        onSuccess(data, variables, onMutateResult, context) {
            queryClient.invalidateQueries({ queryKey: ["posts"] });
            queryClient.invalidateQueries({ queryKey: ["post"] });
            opts?.onSuccess?.(data, variables, onMutateResult, context);
        },
    });
}
