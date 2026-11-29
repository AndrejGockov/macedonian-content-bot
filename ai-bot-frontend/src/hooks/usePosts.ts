import { useCallback, useEffect, useState } from 'react';
import postApi from '../api/postApi.ts';
import type { PageResponse, PostFilter, PostResponse } from '../api/types/post.ts';
import useSnackbar from './useSnackbar.ts';

/**
 * TODO(student): Load a page of extracted posts (postApi.findAll) for the
 * PostsPage, re-fetching whenever the filter or page changes, with
 * loading/error state and a delete action (postApi.delete).
 */
const usePosts = (filter: PostFilter, page: number, size: number) => {
  const { showSnackbar } = useSnackbar();

  const [posts, setPosts] = useState<PageResponse<PostResponse> | null>(null);
  const [loading, setLoading] = useState<boolean>(true);

  const fetch = useCallback(async () => {
    setLoading(true);
    try {
      const response = await postApi.findAll(filter, page, size);
      setPosts(response.data);
    } catch (err) {
      showSnackbar(err instanceof Error ? err.message : 'Failed to load posts.', 'error');
    } finally {
      setLoading(false);
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [JSON.stringify(filter), page, size, showSnackbar]);

  useEffect(() => {
    void fetch();
  }, [fetch]);

  const onDelete = async (id: number) => {
    try {
      await postApi.delete(id.toString());
      await fetch();
    } catch (err) {
      showSnackbar(err instanceof Error ? err.message : 'Failed to delete post.', 'error');
    }
  };

  return { posts, loading, onDelete };
};

export default usePosts;