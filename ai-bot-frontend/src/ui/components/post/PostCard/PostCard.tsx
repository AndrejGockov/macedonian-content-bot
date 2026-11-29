import { Box, Button, Card, CardActions, CardContent, Chip, Typography } from '@mui/material';
import DeleteIcon from '@mui/icons-material/Delete';
import { useNavigate } from 'react-router';
import type { PostResponse } from '../../../../api/types/post.ts';
import usePosts from '../../../../hooks/usePosts.ts';

interface PostCardProps {
    post: PostResponse;
}

/**
 * TODO(student): Show the extracted post: author, content preview, source
 * link, the Macedonian-language confidence, media thumbnails, and whether it
 * is already part of a donation batch. Add navigation to /posts/{id} and a
 * delete action (usePosts().onDelete).
 */
const PostCard = ({ post }: PostCardProps) => {
    const navigate = useNavigate();
    const { onDelete } = usePosts({}, 0, 1);

    const confidence = post.macedonianConfidence ?? 0;

    return (
        <Card sx={{ height: '100%', display: 'flex', flexDirection: 'column' }}>
            <CardContent sx={{ flexGrow: 1 }}>
                <Typography variant='subtitle2'>{post.authorHandle ?? 'unknown author'}</Typography>
                <Typography
                    variant='body2'
                    color='text.secondary'
                    sx={{
                        display: '-webkit-box',
                        WebkitLineClamp: 4,
                        WebkitBoxOrient: 'vertical',
                        overflow: 'hidden',
                        mt: 1
                    }}
                >
                    {post.content ?? '(no content)'}
                </Typography>
                <Box sx={{ display: 'flex', gap: 1, mt: 1, flexWrap: 'wrap' }}>
                    <Chip
                        size='small'
                        label={`MK ${(confidence * 100).toFixed(0)}%`}
                        color={confidence >= 0.6 ? 'success' : 'default'}
                    />
                    {post.mediaItems.length > 0 && <Chip size='small' label={`${post.mediaItems.length} media`}/>}
                    {post.donationBatchId != null
                        ? <Chip size='small' label={`Donated (#${post.donationBatchId})`} color='info'/>
                        : <Chip size='small' label='Not donated'/>}
                </Box>
            </CardContent>
            <CardActions sx={{ justifyContent: 'space-between' }}>
                <Button size='small' onClick={() => navigate(`/posts/${post.id}`)}>Details</Button>
                {post.sourceUrl && (
                    <Button size='small' href={post.sourceUrl} target='_blank' rel='noreferrer'>Source</Button>
                )}
                <Button size='small' color='error' startIcon={<DeleteIcon/>} onClick={() => onDelete(post.id)}>
                    Delete
                </Button>
            </CardActions>
        </Card>
    );
};

export default PostCard;