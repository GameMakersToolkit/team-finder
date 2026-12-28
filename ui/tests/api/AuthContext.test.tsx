import React from "react";
import { describe, expect, it, vi, beforeEach } from "vitest";
import { render, screen, fireEvent } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import {
  AuthContextProvider,
  useAuth,
  useAuthActions,
} from "../../src/api/AuthContext";

const AuthProbe: React.FC<{ jamId?: string }> = ({ jamId }) => {
  const auth = useAuth(jamId);
  const { setToken, logout } = useAuthActions();

  return (
    <div>
      <span data-testid="token">{auth?.token ?? "none"}</span>
      <button onClick={() => setToken("jam-a", "token-a")}>set-a</button>
      <button onClick={() => setToken("jam-b", "token-b")}>set-b</button>
      <button onClick={() => logout("jam-a")}>logout-a</button>
      <button onClick={() => logout("*")}>logout-all</button>
    </div>
  );
};

describe("AuthContext", () => {
  beforeEach(() => {
    localStorage.clear();
    window.history.pushState({}, "", "/jam-a");
  });

  it("throws when hooks are used outside AuthContextProvider", () => {
    const spy = vi.spyOn(console, "error").mockImplementation(() => {});
    const queryClient = new QueryClient();

    expect(() =>
      render(
        <QueryClientProvider client={queryClient}>
          <AuthProbe />
        </QueryClientProvider>
      )
    ).toThrow("useAuth must be used within an AuthContext");

    spy.mockRestore();
  });

  it("stores tokens per jam and supports single-jam and wildcard logout", () => {
    const queryClient = new QueryClient();
    const invalidateSpy = vi.spyOn(queryClient, "invalidateQueries");

    render(
      <AuthContextProvider>
        <QueryClientProvider client={queryClient}>
          <AuthProbe jamId="jam-a" />
        </QueryClientProvider>
      </AuthContextProvider>
    );

    expect(screen.getByTestId("token")).toHaveTextContent("none");

    fireEvent.click(screen.getByText("set-a"));
    fireEvent.click(screen.getByText("set-b"));
    expect(screen.getByTestId("token")).toHaveTextContent("token-a");
    expect(localStorage.getItem("team_finder_auth:jam-a")).toBe("token-a");
    expect(localStorage.getItem("team_finder_auth:jam-b")).toBe("token-b");

    fireEvent.click(screen.getByText("logout-a"));
    expect(screen.getByTestId("token")).toHaveTextContent("none");
    expect(localStorage.getItem("team_finder_auth:jam-a")).toBeNull();
    expect(localStorage.getItem("team_finder_auth:jam-b")).toBe("token-b");
    expect(invalidateSpy).toHaveBeenCalledTimes(1);

    fireEvent.click(screen.getByText("set-a"));
    fireEvent.click(screen.getByText("logout-all"));
    expect(localStorage.getItem("team_finder_auth:jam-a")).toBeNull();
    expect(localStorage.getItem("team_finder_auth:jam-b")).toBeNull();
    expect(invalidateSpy).toHaveBeenCalledTimes(2);
  });
});
