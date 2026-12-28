import {
  useMutation,
  UseMutationOptions,
  UseMutationResult,
  useQueryClient,
} from '@tanstack/react-query';
import { useApiRequest } from "./apiRequest";
import { useContext } from "react";
import { JamSpecificContext } from "../common/components/JamSpecificStyling.tsx";

export interface CreateBotDmMutationVariables {
  recipientId: string;
}

export interface CreateBotDmResponse {
  message: string;
}

export function useCreateBotDmMutation(
  opts?: UseMutationOptions<CreateBotDmResponse, Error, CreateBotDmMutationVariables>
): UseMutationResult<CreateBotDmResponse, Error, CreateBotDmMutationVariables> {
  const theme = useContext(JamSpecificContext);
  const apiRequest = useApiRequest();
  const queryClient = useQueryClient();

  return useMutation({
    ...opts,
    mutationFn: async (variables) => {
      return apiRequest<CreateBotDmResponse>(`/${theme.jamId}/bot/dm`, {
        method: "POST",
        body: variables,
      });
    },
    mutationKey: [theme.jamId, "bot", "dm"],
    onSuccess(data, variables, onMutateResult, context) {
      queryClient.invalidateQueries({ queryKey: [theme.jamId, "bot", "dm"] });
      opts?.onSuccess?.(data, variables, onMutateResult, context);
    },
  });
}
