import { createBrowserRouter } from "react-router-dom";
import { ProtectedRoute } from "@/components/auth/ProtectedRoute";
import { ChatPage } from "@/pages/ChatPage";
import { EvalSessionPage } from "@/pages/EvalSessionPage";
import { LoginPage } from "@/pages/LoginPage";
import { NotFoundPage } from "@/pages/NotFoundPage";
import { RegisterPage } from "@/pages/RegisterPage";
import { WelcomePage } from "@/pages/WelcomePage";
import { ROUTES } from "@/lib/constants";

export const router = createBrowserRouter([
  {
    path: ROUTES.home,
    element: <WelcomePage />,
  },
  {
    path: ROUTES.chat,
    element: (
      <ProtectedRoute>
        <ChatPage />
      </ProtectedRoute>
    ),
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
