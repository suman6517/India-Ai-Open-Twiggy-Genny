import { createBrowserRouter, Navigate } from "react-router-dom";
import { ChatPage } from "@/pages/ChatPage";
import { EvalSessionPage } from "@/pages/EvalSessionPage";
import { LoginPage } from "@/pages/LoginPage";
import { NotFoundPage } from "@/pages/NotFoundPage";
import { RegisterPage } from "@/pages/RegisterPage";
import { ROUTES } from "@/lib/constants";

export const router = createBrowserRouter([
  {
    path: ROUTES.home,
    element: <ChatPage />,
  },
  {
    path: ROUTES.chat,
    element: <Navigate to={ROUTES.home} replace />,
  },
  {
    path: ROUTES.login,
    element: <LoginPage />,
  },
  {
    path: ROUTES.register,
    element: <RegisterPage />,
  },
  {
    path: ROUTES.eval,
    element: <EvalSessionPage />,
  },
  {
    path: "*",
    element: <NotFoundPage />,
  },
]);
