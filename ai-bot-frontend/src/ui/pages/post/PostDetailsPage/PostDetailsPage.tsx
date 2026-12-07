import {
    Alert, Box, Button, Card, CardContent, Chip, CircularProgress, Divider, Grid, LinearProgress, Link as MuiLink,
    Stack, Typography
} from '@mui/material';
import ArrowBackIcon from '@mui/icons-material/ArrowBack';
import DeleteIcon from '@mui/icons-material/Delete';
import OpenInNewIcon from '@mui/icons-material/OpenInNew';
import { useEffect, useState } from 'react';
import { Link, useNavigate, useParams } from 'react-router';
import postApi from '../../../../api/postApi.ts';
import type { PostResponse } from '../../../../api/types/post.ts';
import useSnackbar from '../../../../hooks/useSnackbar.ts';

const confidenceColor = (confidence: number): 'success' | 'warning' | 'error' => {
    if (confidence >= 0.6) return 'success';
    if (confidence >= 0.3) return 'warning';
    return 'error';
};

const PostDetailsPage = () => {
    const { id } = useParams<{ id: string }>();
    const navigate = useNavigate();
    const { showSnackbar } = useSnackbar();

    const [post, setPost] = useState<PostResponse | null>(null);
    const [loading, setLoading] = useState<boolean>(true);
    const [notFound, setNotFound] = useState<boolean>(false);

    useEffect(() => {
        if (!id) {
            return;
        }
        let cancelled = false;

        void (async () => {
            try {
                const response = await postApi.findById(id);
                if (!cancelled) {
                    setPost(response.data);
                }
            } catch (err) {
                if (!cancelled) {
                    setNotFound(true);
                    showSnackbar(err instanceof Error ? err.message : 'Failed to load post.', 'error');
                }
            } finally {
                if (!cancelled) {
                    setLoading(false);
                }
            }
        })();

        return () => {
            cancelled = true;
        };
    }, [id, showSnackbar]);

    const handleDelete = async () => {
        if (!post) {
            return;
        }
        try {
            await postApi.delete(post.id.toString());
            showSnackbar('Post deleted.');
            navigate('/posts');
        } catch (err) {
            showSnackbar(err instanceof Error ? err.message : 'Failed to delete post.', 'error');
        }
    };

    if (loading) {
        return (
            <Box sx={{ display: 'flex', justifyContent: 'center', mt: 4 }}>
                <CircularProgress/>
            </Box>
        );
    }

    if (notFound || !post) {
        return (
            <Box>
                <Button component={Link} to='/posts' startIcon={<ArrowBackIcon/>} sx={{ mb: 2 }}>
                    Back to posts
                </Button>
                <Alert severity='warning'>Post #{id} could not be found.</Alert>
            </Box>
        );
    }

    const confidence = post.macedonianConfidence ?? 0;
    const confidencePercent = Math.round(confidence * 100);
    const donated = post.donationBatchId != null;

    return (
        <Box>
            <Box sx={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', mb: 2, flexWrap: 'wrap', gap: 1 }}>
                <Button component={Link} to='/posts' startIcon={<ArrowBackIcon/>}>
                    Back to posts
                </Button>
                <Button color='error' startIcon={<DeleteIcon/>} onClick={handleDelete}>
                    Delete
                </Button>
            </Box>

            <Typography variant='h5' gutterBottom>Post #{post.id}</Typography>

            <Stack direction='row' spacing={1} sx={{ mb: 3, flexWrap: 'wrap', rowGap: 1 }}>
                <Chip size='small' label={post.socialNetwork}/>
                <Chip size='small' color={confidenceColor(confidence)} label={`MK ${confidencePercent}%`}/>
                {donated
                    ? (
                        <Chip
                            size='small'
                            color='info'
                            component={Link}
                            to='/donations'
                            clickable
                            label={`Donated (batch #${post.donationBatchId})`}
                        />
                    )
                    : <Chip size='small' label='Not donated'/>}
                {post.mediaItems.length > 0 && <Chip size='small' label={`${post.mediaItems.length} media`}/>}
            </Stack>

            <Grid container spacing={3}>
                <Grid size={{ xs: 12, md: 8 }}>
                    <Card>
                        <CardContent>
                            <Typography variant='subtitle2' color='text.secondary' gutterBottom>
                                Content
                            </Typography>
                            <Typography variant='body1' sx={{ whiteSpace: 'pre-wrap', wordBreak: 'break-word' }}>
                                {post.content ?? '(no content)'}
                            </Typography>
                        </CardContent>
                    </Card>

                    {post.mediaItems.length > 0 && (
                        <Card sx={{ mt: 3 }}>
                            <CardContent>
                                <Typography variant='subtitle2' color='text.secondary' gutterBottom>
                                    Media
                                </Typography>
                                <Stack spacing={2}>
                                    {post.mediaItems.map((item) => (
                                        <Box key={item.id}>
                                            {item.type === 'IMAGE'
                                                ? (
                                                    <Box
                                                        component='img'
                                                        src={item.storagePath ?? item.sourceUrl}
                                                        alt={`Media ${item.id}`}
                                                        referrerPolicy='no-referrer'
                                                        sx={{ maxWidth: '100%', maxHeight: 480, borderRadius: 1 }}
                                                    />
                                                )
                                                : (
                                                    <Chip size='small' label='VIDEO' sx={{ mb: 1 }}/>
                                                )}
                                            <Box>
                                                <MuiLink href={item.sourceUrl} target='_blank' rel='noreferrer' variant='body2'>
                                                    {item.sourceUrl}
                                                </MuiLink>
                                            </Box>
                                        </Box>
                                    ))}
                                </Stack>
                            </CardContent>
                        </Card>
                    )}
                </Grid>

                <Grid size={{ xs: 12, md: 4 }}>
                    <Card>
                        <CardContent>
                            <Typography variant='subtitle2' color='text.secondary' gutterBottom>
                                Macedonian confidence
                            </Typography>
                            <Typography variant='h4'>{confidencePercent}%</Typography>
                            <LinearProgress
                                variant='determinate'
                                value={confidencePercent}
                                color={confidenceColor(confidence)}
                                sx={{ mt: 1, height: 8, borderRadius: 4 }}
                            />

                            <Divider sx={{ my: 2 }}/>

                            <Typography variant='subtitle2' color='text.secondary'>Author</Typography>
                            <Typography variant='body2' gutterBottom>
                                {post.authorHandle ? `u/${post.authorHandle}` : 'unknown'}
                            </Typography>

                            <Typography variant='subtitle2' color='text.secondary'>Posted</Typography>
                            <Typography variant='body2' gutterBottom>
                                {post.postedAt ? new Date(post.postedAt).toLocaleString() : 'unknown'}
                            </Typography>

                            <Typography variant='subtitle2' color='text.secondary'>Session</Typography>
                            <Typography variant='body2' gutterBottom>
                                <MuiLink component={Link} to={`/sessions/${post.sessionId}`}>
                                    Session #{post.sessionId}
                                </MuiLink>
                            </Typography>

                            <Typography variant='subtitle2' color='text.secondary'>External ID</Typography>
                            <Typography variant='body2' gutterBottom sx={{ wordBreak: 'break-all' }}>
                                {post.externalId ?? 'n/a'}
                            </Typography>

                            <Typography variant='subtitle2' color='text.secondary'>Donation</Typography>
                            <Typography variant='body2' gutterBottom>
                                {donated ? `Part of batch #${post.donationBatchId}` : 'Not part of any batch yet'}
                            </Typography>

                            {post.sourceUrl && (
                                <Button
                                    fullWidth
                                    variant='outlined'
                                    sx={{ mt: 2 }}
                                    endIcon={<OpenInNewIcon/>}
                                    href={post.sourceUrl}
                                    target='_blank'
                                    rel='noreferrer'
                                >
                                    Open source
                                </Button>
                            )}
                        </CardContent>
                    </Card>
                </Grid>
            </Grid>
        </Box>
    );
};

export default PostDetailsPage;