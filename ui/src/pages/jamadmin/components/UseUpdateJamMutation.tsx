import { useMutation, UseMutationOptions, UseMutationResult, useQueryClient } from "@tanstack/react-query";
import { useApiRequest } from "../../../api/apiRequest.ts";
import { getJamId } from "../../../common/utils/getJamId.ts";
import { Jam } from "../../../common/models/jam.ts";

export interface UpdateJamMutationVariables {
  jamId: string;
  status?: string;
  start: string | number;
  end: string | number;
  styles: Record<string, string>;
  discordEnabled?: boolean;
  guildId?: string;
  guildInviteLink?: string;
  channelId?: string;
}

export function useUpdateJamMutation(
  opts?: UseMutationOptions<Jam, Error, UpdateJamMutationVariables>
): UseMutationResult<Jam, Error, UpdateJamMutationVariables> {
  const jamId = getJamId();
  const apiRequest = useApiRequest();
  const queryClient = useQueryClient();

  return useMutation({
    ...opts,
    mutationFn: async (variables) => {
      return apiRequest<Jam>(`/jams/${jamId}`, {
        method: "PUT",
        body: variables,
      });
    },
    mutationKey: ["jam", jamId, "update"],
    onSuccess(data, variables, onMutateResult, context) {
      queryClient.invalidateQueries({ queryKey: ["jam", jamId] });
      queryClient.invalidateQueries({ queryKey: ["jams"] });
      opts?.onSuccess?.(data, variables, onMutateResult, context);
    },
  });
}
