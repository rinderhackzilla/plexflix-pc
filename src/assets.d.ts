// Vite turns imported assets into URLs.
declare module "*.png" {
  const url: string;
  export default url;
}
